package com.wakalrm.api.alarms;

import com.wakalrm.core.alarm.AlarmStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AlarmInstanceRepository extends JpaRepository<AlarmInstanceEntity, UUID> {

    Optional<AlarmInstanceEntity> findTopByAlarmIdOrderByScheduledForDesc(UUID alarmId);

    List<AlarmInstanceEntity> findAllByAlarmIdAndStatus(UUID alarmId, AlarmStatus status);

    boolean existsByAlarmIdAndScheduledFor(UUID alarmId, Instant scheduledFor);

    void deleteAllByAlarmIdAndStatus(UUID alarmId, AlarmStatus status);
}
