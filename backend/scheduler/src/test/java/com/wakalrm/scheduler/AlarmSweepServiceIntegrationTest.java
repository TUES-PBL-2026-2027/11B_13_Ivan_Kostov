package com.wakalrm.scheduler;

import com.wakalrm.core.alarm.AlarmStatus;
import com.wakalrm.core.alarm.AlarmTimingPolicy;
import com.wakalrm.core.realtime.GroupEventMessage;
import com.wakalrm.core.realtime.GroupEventType;
import com.wakalrm.core.realtime.RealtimeChannels;
import com.wakalrm.core.realtime.TimingPolicySnapshot;
import com.wakalrm.scheduler.sweep.AlarmSweepService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class AlarmSweepServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    }

    @Autowired
    private AlarmSweepService sweepService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private RedisConnectionFactory redisConnectionFactory;

    @Autowired
    private ObjectMapper objectMapper;

    private UUID userId;
    private UUID groupId;
    private UUID alarmId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE group_challenge_votes,
                               challenge_attempts,
                               nudges,
                               custom_sounds,
                               alarm_instances,
                               alarm_days,
                               alarms,
                               group_members,
                               groups,
                               users
                CASCADE
                """);
        redisTemplate.delete(RealtimeChannels.REDIS_TIMING_POLICY_KEY);

        userId = jdbcTemplate.queryForObject("""
                INSERT INTO users (email, username, password_hash)
                VALUES ('alice@sched.dev', 'alice', '$2a$10$hashhashhashhashhashhashhashhashhashhashhash')
                RETURNING id
                """, UUID.class);

        groupId = jdbcTemplate.queryForObject("""
                INSERT INTO groups (name, invite_code, created_by)
                VALUES ('Morning Club', 'SCHED123', ?)
                RETURNING id
                """, UUID.class, userId);

        jdbcTemplate.update(
                "INSERT INTO group_members (group_id, user_id, role) VALUES (?, ?, 'OWNER')",
                groupId, userId
        );

        alarmId = jdbcTemplate.queryForObject("""
                INSERT INTO alarms (group_id, user_id, label, target_time, timezone, is_recurring, enabled)
                VALUES (?, ?, 'Wake Up', '07:00:00', 'Europe/Sofia', TRUE, TRUE)
                RETURNING id
                """, UUID.class, groupId, userId);
    }

    @Test
    void allFourSweepsTransitionStateUpdateChallengeAttemptsAndPublishRedisEvents() throws Exception {
        // Configure Demo timing policy in Redis (5s grace, 10s idle, 20s critical)
        redisTemplate.opsForValue().set(
                RealtimeChannels.REDIS_TIMING_POLICY_KEY,
                objectMapper.writeValueAsString(TimingPolicySnapshot.from(AlarmTimingPolicy.demo()))
        );

        BlockingQueue<GroupEventMessage> receivedEvents = new LinkedBlockingQueue<>();
        RedisMessageListenerContainer listenerContainer = startRedisSubscriber(receivedEvents);

        try {
            Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

            // 1. SCHEDULED -> RINGING
            UUID instanceId = jdbcTemplate.queryForObject("""
                    INSERT INTO alarm_instances (alarm_id, scheduled_for, status)
                    VALUES (?, ?, 'SCHEDULED')
                    RETURNING id
                    """, UUID.class, alarmId, Timestamp.from(now.minusSeconds(2)));

            assertEquals(1, sweepService.sweepDueAlarms());
            assertEquals("RINGING", fetchStatus(instanceId));

            GroupEventMessage triggered = receivedEvents.poll(5, TimeUnit.SECONDS);
            assertNotNull(triggered);
            assertEquals(GroupEventType.ALARM_TRIGGERED, triggered.eventType());
            assertEquals(AlarmStatus.RINGING, triggered.status());
            assertEquals(groupId, triggered.groupId());
            assertEquals("alice", triggered.username());

            // 2. RINGING -> OVERSLEEPING (simulate 6s elapsed > 5s Demo grace period)
            jdbcTemplate.update(
                    "UPDATE alarm_instances SET ring_started_at = ? WHERE id = ?",
                    Timestamp.from(now.minusSeconds(6)), instanceId
            );

            assertEquals(1, sweepService.sweepGracePeriodExpired());
            assertEquals("OVERSLEEPING", fetchStatus(instanceId));

            GroupEventMessage overslept = receivedEvents.poll(5, TimeUnit.SECONDS);
            assertNotNull(overslept);
            assertEquals(GroupEventType.USER_OVERSLEPT, overslept.eventType());
            assertEquals(AlarmStatus.OVERSLEEPING, overslept.status());

            // 3. SOLVING -> OVERSLEEPING after 11s idle (> 10s Demo idle, < 20s critical)
            Instant oversleepStart = now.minusSeconds(12);
            Instant staleActivity = now.minusSeconds(11);
            jdbcTemplate.update("""
                    UPDATE alarm_instances
                    SET status = 'SOLVING',
                        oversleep_started_at = ?,
                        last_activity_at = ?
                    WHERE id = ?
                    """, Timestamp.from(oversleepStart), Timestamp.from(staleActivity), instanceId);

            UUID attemptId = jdbcTemplate.queryForObject("""
                    INSERT INTO challenge_attempts (alarm_instance_id, challenge_type, payload_json, status, started_at)
                    VALUES (?, 'QUICK_MATH', '{"questions":[]}'::jsonb, 'ACTIVE', ?)
                    RETURNING id
                    """, UUID.class, instanceId, Timestamp.from(staleActivity));

            assertEquals(1, sweepService.sweepSolvingIdleTimeouts());
            assertEquals("OVERSLEEPING", fetchStatus(instanceId));

            String attemptStatus = jdbcTemplate.queryForObject(
                    "SELECT status FROM challenge_attempts WHERE id = ?",
                    String.class, attemptId
            );
            Timestamp attemptCompletedAt = jdbcTemplate.queryForObject(
                    "SELECT completed_at FROM challenge_attempts WHERE id = ?",
                    Timestamp.class, attemptId
            );
            assertEquals("TIMED_OUT", attemptStatus);
            assertNotNull(attemptCompletedAt);

            GroupEventMessage timedOut = receivedEvents.poll(5, TimeUnit.SECONDS);
            assertNotNull(timedOut);
            assertEquals(GroupEventType.CHALLENGE_TIMED_OUT, timedOut.eventType());
            assertEquals(AlarmStatus.OVERSLEEPING, timedOut.status());

            // 4. OVERSLEEPING -> CRITICAL_OVERSLEEP after 25s oversleep (> 20s Demo critical threshold)
            jdbcTemplate.update(
                    "UPDATE alarm_instances SET oversleep_started_at = ? WHERE id = ?",
                    Timestamp.from(now.minusSeconds(25)), instanceId
            );

            assertEquals(1, sweepService.sweepCriticalEscalations());
            assertEquals("CRITICAL_OVERSLEEP", fetchStatus(instanceId));

            GroupEventMessage critical = receivedEvents.poll(5, TimeUnit.SECONDS);
            assertNotNull(critical);
            assertEquals(GroupEventType.USER_CRITICAL_OVERSLEEP, critical.eventType());
            assertEquals(AlarmStatus.CRITICAL_OVERSLEEP, critical.status());
        } finally {
            listenerContainer.stop();
            listenerContainer.destroy();
        }
    }

    @Test
    void solvingIdleTimeoutRevertsDirectlyToCriticalWhenTotalOversleepExceedsThreshold() {
        redisTemplate.opsForValue().set(
                RealtimeChannels.REDIS_TIMING_POLICY_KEY,
                objectMapper.writeValueAsString(TimingPolicySnapshot.from(AlarmTimingPolicy.demo()))
        );

        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        UUID instanceId = jdbcTemplate.queryForObject("""
                INSERT INTO alarm_instances (
                    alarm_id, scheduled_for, status, ring_started_at, oversleep_started_at, last_activity_at
                )
                VALUES (?, ?, 'SOLVING', ?, ?, ?)
                RETURNING id
                """,
                UUID.class,
                alarmId,
                Timestamp.from(now.minusSeconds(40)),
                Timestamp.from(now.minusSeconds(35)),
                Timestamp.from(now.minusSeconds(25)), // > 20s Demo critical
                Timestamp.from(now.minusSeconds(12))  // > 10s Demo idle
        );

        assertEquals(1, sweepService.sweepSolvingIdleTimeouts());
        assertEquals("CRITICAL_OVERSLEEP", fetchStatus(instanceId));
    }

    @Test
    void sweepUsesForUpdateSkipLockedAndSkipsRowsLockedByAnotherTransaction() throws Exception {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        UUID lockedInstanceId = jdbcTemplate.queryForObject("""
                INSERT INTO alarm_instances (alarm_id, scheduled_for, status)
                VALUES (?, ?, 'SCHEDULED')
                RETURNING id
                """, UUID.class, alarmId, Timestamp.from(now.minusSeconds(5)));

        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT id FROM alarm_instances WHERE id = ? FOR UPDATE")) {
                ps.setObject(1, lockedInstanceId);
                try (ResultSet rs = ps.executeQuery()) {
                    assertTrue(rs.next());
                }
            }

            // While another transaction holds the row lock, the sweep must skip it immediately without blocking
            assertEquals(0, sweepService.sweepDueAlarms());
            conn.rollback();
        }

        // Once the lock is released, the sweep transitions the row cleanly
        assertEquals(1, sweepService.sweepDueAlarms());
        assertEquals("RINGING", fetchStatus(lockedInstanceId));
    }

    private String fetchStatus(UUID instanceId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM alarm_instances WHERE id = ?",
                String.class,
                instanceId
        );
    }

    private RedisMessageListenerContainer startRedisSubscriber(BlockingQueue<GroupEventMessage> queue)
            throws InterruptedException {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(redisConnectionFactory);
        MessageListener listener = (message, pattern) -> {
            String raw = new String(message.getBody(), StandardCharsets.UTF_8);
            queue.add(objectMapper.readValue(raw, GroupEventMessage.class));
        };
        container.addMessageListener(listener, ChannelTopic.of(RealtimeChannels.REDIS_GROUP_EVENTS_CHANNEL));
        container.afterPropertiesSet();
        container.start();
        // Brief pause to ensure Redis SUBSCRIBE handshake completes before publishing
        Thread.sleep(200);
        return container;
    }
}
