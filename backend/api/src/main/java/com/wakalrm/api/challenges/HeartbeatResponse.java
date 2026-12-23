package com.wakalrm.api.challenges;

import com.wakalrm.core.alarm.AlarmStatus;

import java.time.Instant;
import java.util.UUID;

public record HeartbeatResponse(
        UUID alarmInstanceId,
        AlarmStatus status,
        Instant lastActivityAt,
        long idleTimeoutSeconds
) {
}
