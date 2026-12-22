package com.wakalrm.api.alarms;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "alarm_days")
public class AlarmDayEntity {

    @EmbeddedId
    private AlarmDayId id;

    protected AlarmDayEntity() {
    }

    public AlarmDayEntity(UUID alarmId, short dayOfWeek) {
        this.id = new AlarmDayId(alarmId, dayOfWeek);
    }

    public AlarmDayId getId() {
        return id;
    }

    public UUID getAlarmId() {
        return id.getAlarmId();
    }

    public short getDayOfWeek() {
        return id.getDayOfWeek();
    }
}
