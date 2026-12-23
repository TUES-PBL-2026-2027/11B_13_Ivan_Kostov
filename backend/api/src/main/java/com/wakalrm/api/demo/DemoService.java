package com.wakalrm.api.demo;

import com.wakalrm.api.alarms.AlarmEntity;
import com.wakalrm.api.alarms.AlarmInstanceEntity;
import com.wakalrm.api.alarms.AlarmInstanceRepository;
import com.wakalrm.api.alarms.AlarmRepository;
import com.wakalrm.api.auth.UserEntity;
import com.wakalrm.api.auth.UserRepository;
import com.wakalrm.api.common.ApiException;
import com.wakalrm.api.realtime.GroupEventPublisher;
import com.wakalrm.api.realtime.TimingPolicyStore;
import com.wakalrm.core.alarm.AlarmInstanceDomain;
import com.wakalrm.core.alarm.AlarmStatus;
import com.wakalrm.core.alarm.AlarmTimingPolicy;
import com.wakalrm.core.realtime.GroupEventMessage;
import com.wakalrm.core.realtime.GroupEventType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
public class DemoService {

    private static final List<AlarmStatus> ACTIVE_STATUSES = List.of(
            AlarmStatus.RINGING,
            AlarmStatus.OVERSLEEPING,
            AlarmStatus.CRITICAL_OVERSLEEP,
            AlarmStatus.SOLVING
    );

    private final AlarmRepository alarmRepository;
    private final AlarmInstanceRepository alarmInstanceRepository;
    private final UserRepository userRepository;
    private final TimingPolicyStore timingPolicyStore;
    private final GroupEventPublisher groupEventPublisher;
    private final Clock clock;

    public DemoService(
            AlarmRepository alarmRepository,
            AlarmInstanceRepository alarmInstanceRepository,
            UserRepository userRepository,
            TimingPolicyStore timingPolicyStore,
            GroupEventPublisher groupEventPublisher,
            Clock clock
    ) {
        this.alarmRepository = alarmRepository;
        this.alarmInstanceRepository = alarmInstanceRepository;
        this.userRepository = userRepository;
        this.timingPolicyStore = timingPolicyStore;
        this.groupEventPublisher = groupEventPublisher;
        this.clock = clock;
    }

    public DemoTimersResponse getTimers() {
        return DemoTimersResponse.from(timingPolicyStore.currentPolicy());
    }

    public DemoTimersResponse updateTimers(DemoTimersRequest request) {
        if (request != null && Boolean.TRUE.equals(request.resetToDefaults())) {
            return DemoTimersResponse.from(timingPolicyStore.resetToDefault());
        }

        if (request == null || (request.gracePeriodSeconds() == null
                && request.idleTimeoutSeconds() == null
                && request.criticalOversleepSeconds() == null)) {
            return DemoTimersResponse.from(timingPolicyStore.updatePolicy(AlarmTimingPolicy.demo()));
        }

        AlarmTimingPolicy current = timingPolicyStore.currentPolicy();
        Duration grace = request.gracePeriodSeconds() != null
                ? Duration.ofSeconds(request.gracePeriodSeconds())
                : current.gracePeriod();
        Duration idle = request.idleTimeoutSeconds() != null
                ? Duration.ofSeconds(request.idleTimeoutSeconds())
                : current.idleTimeout();
        Duration critical = request.criticalOversleepSeconds() != null
                ? Duration.ofSeconds(request.criticalOversleepSeconds())
                : current.criticalOversleepThreshold();

        AlarmTimingPolicy updated = new AlarmTimingPolicy(grace, idle, critical);
        return DemoTimersResponse.from(timingPolicyStore.updatePolicy(updated));
    }

    @Transactional
    public DemoTriggerResponse triggerNow(UUID currentUserId, UUID alarmId, boolean immediate) {
        AlarmEntity alarm = alarmRepository.findById(alarmId)
                .orElseThrow(() -> ApiException.notFound("Alarm not found"));

        if (!alarm.getUserId().equals(currentUserId)) {
            throw ApiException.forbidden("You can only demo-trigger your own alarms");
        }
        if (!alarm.isEnabled()) {
            throw ApiException.conflict("Cannot trigger a disabled alarm");
        }
        if (alarmInstanceRepository.existsByAlarmIdAndStatusIn(alarmId, ACTIVE_STATUSES)) {
            throw ApiException.conflict("Alarm already has an active instance in progress");
        }

        // Remove pending future SCHEDULED instances so the demo instance is latest on v_group_live_status
        alarmInstanceRepository.deleteAllByAlarmIdAndStatus(alarmId, AlarmStatus.SCHEDULED);
        alarmInstanceRepository.flush();

        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        while (alarmInstanceRepository.existsByAlarmIdAndScheduledFor(alarmId, now)) {
            now = now.plus(1, ChronoUnit.MICROS);
        }

        AlarmInstanceEntity entity = alarmInstanceRepository.save(
                new AlarmInstanceEntity(alarmId, now, AlarmStatus.SCHEDULED)
        );

        if (immediate) {
            UserEntity owner = userRepository.findById(alarm.getUserId())
                    .orElseThrow(() -> ApiException.notFound("Alarm owner not found"));

            AlarmInstanceDomain domain = AlarmInstanceDomain.rehydrate(
                    entity.getId(),
                    entity.getAlarmId(),
                    alarm.getGroupId(),
                    alarm.getUserId(),
                    entity.getScheduledFor(),
                    entity.getStatus(),
                    entity.getRingStartedAt(),
                    entity.getOversleepStartedAt(),
                    entity.getLastActivityAt(),
                    entity.getWokenUpAt()
            );
            domain.trigger(now);

            entity.setStatus(domain.status());
            entity.setRingStartedAt(domain.ringStartedAt());
            entity = alarmInstanceRepository.save(entity);

            groupEventPublisher.publishAfterCommit(new GroupEventMessage(
                    GroupEventType.ALARM_TRIGGERED,
                    domain.groupId(),
                    domain.id(),
                    domain.alarmId(),
                    domain.ownerUserId(),
                    owner.getUsername(),
                    domain.status(),
                    domain.scheduledFor(),
                    domain.ringStartedAt(),
                    domain.oversleepStartedAt(),
                    domain.lastActivityAt(),
                    domain.wokenUpAt(),
                    now
            ));
        }

        return new DemoTriggerResponse(
                entity.getId(),
                entity.getAlarmId(),
                alarm.getGroupId(),
                entity.getScheduledFor(),
                entity.getStatus(),
                entity.getRingStartedAt()
        );
    }
}
