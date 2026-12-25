package com.wakalrm.api.alarms;

import com.wakalrm.core.alarm.AlarmStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AlarmInstanceRepository extends JpaRepository<AlarmInstanceEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ai FROM AlarmInstanceEntity ai WHERE ai.id = :id")
    Optional<AlarmInstanceEntity> findByIdForUpdate(@Param("id") UUID id);

    Optional<AlarmInstanceEntity> findTopByAlarmIdOrderByScheduledForDesc(UUID alarmId);

    List<AlarmInstanceEntity> findAllByAlarmIdAndStatus(UUID alarmId, AlarmStatus status);

    boolean existsByAlarmIdAndScheduledFor(UUID alarmId, Instant scheduledFor);

    boolean existsByAlarmIdAndStatusIn(UUID alarmId, Collection<AlarmStatus> statuses);

    void deleteAllByAlarmIdAndStatus(UUID alarmId, AlarmStatus status);

    @Query("""
            SELECT COUNT(ai) > 0
            FROM AlarmInstanceEntity ai
            JOIN AlarmEntity a ON a.id = ai.alarmId
            WHERE a.groupId = :groupId
              AND a.userId = :userId
              AND ai.status = com.wakalrm.core.alarm.AlarmStatus.AWAKE
              AND ai.wokenUpAt >= :since
            """)
    boolean existsAwakeInGroupSince(
            @Param("groupId") UUID groupId,
            @Param("userId") UUID userId,
            @Param("since") Instant since
    );
}
