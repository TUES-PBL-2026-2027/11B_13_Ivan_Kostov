package com.wakalrm.api.alarms;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface AlarmDayRepository extends JpaRepository<AlarmDayEntity, AlarmDayId> {

    List<AlarmDayEntity> findAllByIdAlarmIdOrderByIdDayOfWeekAsc(UUID alarmId);

    List<AlarmDayEntity> findAllByIdAlarmIdInOrderByIdDayOfWeekAsc(Collection<UUID> alarmIds);

    void deleteAllByIdAlarmId(UUID alarmId);
}
