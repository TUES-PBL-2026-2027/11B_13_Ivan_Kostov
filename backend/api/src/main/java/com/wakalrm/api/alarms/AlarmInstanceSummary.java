package com.wakalrm.api.alarms;

import com.wakalrm.core.alarm.AlarmStatus;

import java.time.Instant;
import java.util.UUID;

public record AlarmInstanceSummary(
        UUID id,
        Instant scheduledFor,
        AlarmStatus status
) {

    public static AlarmInstanceSummary from(AlarmInstanceEntity entity) {
        return new AlarmInstanceSummary(entity.getId(), entity.getScheduledFor(), entity.getStatus());
    }
}
