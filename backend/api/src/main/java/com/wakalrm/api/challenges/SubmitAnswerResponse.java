package com.wakalrm.api.challenges;

import com.wakalrm.core.alarm.AlarmStatus;

import java.time.Instant;
import java.util.UUID;

public record SubmitAnswerResponse(
        UUID alarmInstanceId,
        UUID attemptId,
        AlarmStatus status,
        boolean solved,
        Instant wokenUpAt,
        Instant lastActivityAt,
        String message
) {
}
