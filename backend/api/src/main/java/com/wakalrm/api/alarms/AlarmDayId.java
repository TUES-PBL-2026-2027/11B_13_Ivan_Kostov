package com.wakalrm.api.alarms;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class AlarmDayId implements Serializable {

    @Column(name = "alarm_id", nullable = false)
    private UUID alarmId;

    @Column(name = "day_of_week", nullable = false)
    private Short dayOfWeek;

    protected AlarmDayId() {
    }

    public AlarmDayId(UUID alarmId, short dayOfWeek) {
        this.alarmId = alarmId;
        this.dayOfWeek = dayOfWeek;
    }

    public UUID getAlarmId() {
        return alarmId;
    }

    public Short getDayOfWeek() {
        return dayOfWeek;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AlarmDayId that)) return false;
        return Objects.equals(alarmId, that.alarmId) && Objects.equals(dayOfWeek, that.dayOfWeek);
    }

    @Override
    public int hashCode() {
        return Objects.hash(alarmId, dayOfWeek);
    }
}
