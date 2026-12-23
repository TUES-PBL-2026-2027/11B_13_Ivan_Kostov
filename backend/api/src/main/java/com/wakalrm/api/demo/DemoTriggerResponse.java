package com.wakalrm.api.demo;

import com.wakalrm.core.alarm.AlarmStatus;

import java.time.Instant;
import java.util.UUID;

public record DemoTriggerResponse(
        UUID alarmInstanceId,
        UUID alarmId,
        UUID groupId,
        Instant scheduledFor,
        AlarmStatus status,
        Instant ringStartedAt
) {
}
