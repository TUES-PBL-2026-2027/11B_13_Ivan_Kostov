package com.wakalrm.scheduler.sweep;

import com.wakalrm.core.alarm.AlarmInstanceDomain;
import com.wakalrm.core.alarm.AlarmStatus;
import com.wakalrm.core.alarm.AlarmTimingPolicy;
import com.wakalrm.core.realtime.GroupEventMessage;
import com.wakalrm.core.realtime.GroupEventType;
import com.wakalrm.scheduler.config.SchedulerProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Executes the four periodic alarm lifecycle sweeps using transactional
 * {@code SELECT ... FOR UPDATE OF ai SKIP LOCKED} row locking, delegating every
 * state-machine transition to the pure-Java {@link AlarmInstanceDomain} aggregate.
 */
@Service
public class AlarmSweepService {

    private static final Logger log = LoggerFactory.getLogger(AlarmSweepService.class);

    private static final String BASE_SELECT = """
            SELECT ai.id,
                   ai.alarm_id,
                   a.group_id,
                   a.user_id,
                   u.username,
                   ai.scheduled_for,
                   ai.status,
                   ai.ring_started_at,
                   ai.oversleep_started_at,
                   ai.last_activity_at,
                   ai.woken_up_at
            FROM alarm_instances ai
            JOIN alarms a ON a.id = ai.alarm_id
            JOIN users u ON u.id = a.user_id
            """;

    private static final String SELECT_DUE_SCHEDULED_SQL = BASE_SELECT + """
            WHERE ai.status = 'SCHEDULED'
              AND a.enabled = TRUE
              AND ai.scheduled_for <= ?
            ORDER BY ai.scheduled_for ASC
            LIMIT ?
            FOR UPDATE OF ai SKIP LOCKED
            """;

    private static final String SELECT_EXPIRED_RINGING_SQL = BASE_SELECT + """
            WHERE ai.status = 'RINGING'
              AND ai.ring_started_at IS NOT NULL
              AND ai.ring_started_at <= ?
            ORDER BY ai.ring_started_at ASC
            LIMIT ?
            FOR UPDATE OF ai SKIP LOCKED
            """;

    private static final String SELECT_IDLE_SOLVING_SQL = BASE_SELECT + """
            WHERE ai.status = 'SOLVING'
              AND ai.last_activity_at IS NOT NULL
              AND ai.last_activity_at <= ?
            ORDER BY ai.last_activity_at ASC
            LIMIT ?
            FOR UPDATE OF ai SKIP LOCKED
            """;

    private static final String SELECT_CRITICAL_OVERSLEEP_SQL = BASE_SELECT + """
            WHERE ai.status = 'OVERSLEEPING'
              AND ai.oversleep_started_at IS NOT NULL
              AND ai.oversleep_started_at <= ?
            ORDER BY ai.oversleep_started_at ASC
            LIMIT ?
            FOR UPDATE OF ai SKIP LOCKED
            """;

    private static final String UPDATE_INSTANCE_SQL = """
            UPDATE alarm_instances
            SET status = ?,
                ring_started_at = ?,
                oversleep_started_at = ?,
                last_activity_at = ?,
                woken_up_at = ?,
                version = version + 1
            WHERE id = ?
            """;

    private static final String TIMEOUT_ACTIVE_CHALLENGES_SQL = """
            UPDATE challenge_attempts
            SET status = 'TIMED_OUT',
                completed_at = GREATEST(?, started_at)
            WHERE alarm_instance_id = ?
              AND status = 'ACTIVE'
            """;

    private final JdbcTemplate jdbcTemplate;
    private final TimingPolicyProvider timingPolicyProvider;
    private final SchedulerEventPublisher eventPublisher;
    private final SchedulerProperties properties;
    private final Clock clock;

    public AlarmSweepService(
            JdbcTemplate jdbcTemplate,
            TimingPolicyProvider timingPolicyProvider,
            SchedulerEventPublisher eventPublisher,
            SchedulerProperties properties,
            Clock clock
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.timingPolicyProvider = timingPolicyProvider;
        this.eventPublisher = eventPublisher;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Sweep 1: {@code SCHEDULED -> RINGING} once {@code scheduled_for <= now}.
     */
    @Transactional
    public int sweepDueAlarms() {
        Instant now = nowMicros();
        List<LockedInstanceRow> rows = jdbcTemplate.query(
                SELECT_DUE_SCHEDULED_SQL,
                this::mapRow,
                Timestamp.from(now),
                properties.batchSize()
        );
        if (rows.isEmpty()) {
            return 0;
        }

        List<GroupEventMessage> events = new ArrayList<>(rows.size());
        for (LockedInstanceRow row : rows) {
            AlarmInstanceDomain domain = row.toDomain();
            domain.trigger(now);
            persistState(domain);
            events.add(toEvent(GroupEventType.ALARM_TRIGGERED, row.username(), domain, now));
        }

        eventPublisher.publishAllAfterCommit(events);
        log.info("Triggered {} due alarm instance(s) -> RINGING", events.size());
        return events.size();
    }

    /**
     * Sweep 2: {@code RINGING -> OVERSLEEPING} once the configured grace period elapses.
     */
    @Transactional
    public int sweepGracePeriodExpired() {
        Instant now = nowMicros();
        AlarmTimingPolicy policy = timingPolicyProvider.currentPolicy();
        Instant cutoff = now.minus(policy.gracePeriod());

        List<LockedInstanceRow> rows = jdbcTemplate.query(
                SELECT_EXPIRED_RINGING_SQL,
                this::mapRow,
                Timestamp.from(cutoff),
                properties.batchSize()
        );
        if (rows.isEmpty()) {
            return 0;
        }

        List<GroupEventMessage> events = new ArrayList<>(rows.size());
        for (LockedInstanceRow row : rows) {
            AlarmInstanceDomain domain = row.toDomain();
            domain.expireGracePeriod(now, policy);
            persistState(domain);
            events.add(toEvent(GroupEventType.USER_OVERSLEPT, row.username(), domain, now));
        }

        eventPublisher.publishAllAfterCommit(events);
        log.info("Expired grace period for {} alarm instance(s) -> OVERSLEEPING", events.size());
        return events.size();
    }

    /**
     * Sweep 3: {@code SOLVING -> OVERSLEEPING} (or {@code CRITICAL_OVERSLEEP} if total oversleep
     * already reached the critical threshold) after the configured idle timeout.
     * Marks any active {@code challenge_attempts} rows as {@code TIMED_OUT}.
     */
    @Transactional
    public int sweepSolvingIdleTimeouts() {
        Instant now = nowMicros();
        AlarmTimingPolicy policy = timingPolicyProvider.currentPolicy();
        Instant cutoff = now.minus(policy.idleTimeout());

        List<LockedInstanceRow> rows = jdbcTemplate.query(
                SELECT_IDLE_SOLVING_SQL,
                this::mapRow,
                Timestamp.from(cutoff),
                properties.batchSize()
        );
        if (rows.isEmpty()) {
            return 0;
        }

        List<GroupEventMessage> events = new ArrayList<>(rows.size());
        for (LockedInstanceRow row : rows) {
            AlarmInstanceDomain domain = row.toDomain();
            domain.onIdleTimeout(now, policy);

            jdbcTemplate.update(TIMEOUT_ACTIVE_CHALLENGES_SQL, Timestamp.from(now), domain.id());
            persistState(domain);
            events.add(toEvent(GroupEventType.CHALLENGE_TIMED_OUT, row.username(), domain, now));
        }

        eventPublisher.publishAllAfterCommit(events);
        log.info("Timed out {} idle SOLVING alarm instance(s)", events.size());
        return events.size();
    }

    /**
     * Sweep 4: {@code OVERSLEEPING -> CRITICAL_OVERSLEEP} once total oversleep reaches
     * the configured critical threshold (default 5 minutes, 20 seconds in Demo mode).
     */
    @Transactional
    public int sweepCriticalEscalations() {
        Instant now = nowMicros();
        AlarmTimingPolicy policy = timingPolicyProvider.currentPolicy();
        Instant cutoff = now.minus(policy.criticalOversleepThreshold());

        List<LockedInstanceRow> rows = jdbcTemplate.query(
                SELECT_CRITICAL_OVERSLEEP_SQL,
                this::mapRow,
                Timestamp.from(cutoff),
                properties.batchSize()
        );
        if (rows.isEmpty()) {
            return 0;
        }

        List<GroupEventMessage> events = new ArrayList<>(rows.size());
        for (LockedInstanceRow row : rows) {
            AlarmInstanceDomain domain = row.toDomain();
            domain.escalateToCritical(now, policy);
            persistState(domain);
            events.add(toEvent(GroupEventType.USER_CRITICAL_OVERSLEEP, row.username(), domain, now));
        }

        eventPublisher.publishAllAfterCommit(events);
        log.info("Escalated {} oversleeping alarm instance(s) -> CRITICAL_OVERSLEEP", events.size());
        return events.size();
    }

    private void persistState(AlarmInstanceDomain domain) {
        jdbcTemplate.update(
                UPDATE_INSTANCE_SQL,
                domain.status().name(),
                toTimestamp(domain.ringStartedAt()),
                toTimestamp(domain.oversleepStartedAt()),
                toTimestamp(domain.lastActivityAt()),
                toTimestamp(domain.wokenUpAt()),
                domain.id()
        );
    }

    private Instant nowMicros() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }

    private LockedInstanceRow mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new LockedInstanceRow(
                rs.getObject("id", UUID.class),
                rs.getObject("alarm_id", UUID.class),
                rs.getObject("group_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("username"),
                toInstant(rs.getTimestamp("scheduled_for")),
                AlarmStatus.valueOf(rs.getString("status")),
                toInstant(rs.getTimestamp("ring_started_at")),
                toInstant(rs.getTimestamp("oversleep_started_at")),
                toInstant(rs.getTimestamp("last_activity_at")),
                toInstant(rs.getTimestamp("woken_up_at"))
        );
    }

    private static GroupEventMessage toEvent(
            GroupEventType eventType,
            String username,
            AlarmInstanceDomain domain,
            Instant occurredAt
    ) {
        return new GroupEventMessage(
                eventType,
                domain.groupId(),
                domain.id(),
                domain.alarmId(),
                domain.ownerUserId(),
                username,
                domain.status(),
                domain.scheduledFor(),
                domain.ringStartedAt(),
                domain.oversleepStartedAt(),
                domain.lastActivityAt(),
                domain.wokenUpAt(),
                occurredAt
        );
    }

    private static Instant toInstant(Timestamp ts) {
        return ts != null ? ts.toInstant() : null;
    }

    private static Timestamp toTimestamp(Instant instant) {
        return instant != null ? Timestamp.from(instant) : null;
    }

    private record LockedInstanceRow(
            UUID id,
            UUID alarmId,
            UUID groupId,
            UUID userId,
            String username,
            Instant scheduledFor,
            AlarmStatus status,
            Instant ringStartedAt,
            Instant oversleepStartedAt,
            Instant lastActivityAt,
            Instant wokenUpAt
    ) {

        AlarmInstanceDomain toDomain() {
            return AlarmInstanceDomain.rehydrate(
                    id,
                    alarmId,
                    groupId,
                    userId,
                    scheduledFor,
                    status,
                    ringStartedAt,
                    oversleepStartedAt,
                    lastActivityAt,
                    wokenUpAt
            );
        }
    }
}
