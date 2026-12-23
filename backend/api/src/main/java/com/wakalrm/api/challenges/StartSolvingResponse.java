package com.wakalrm.api.challenges;

import com.wakalrm.core.alarm.AlarmStatus;
import com.wakalrm.core.challenge.ChallengePayload;
import com.wakalrm.core.challenge.ChallengeType;

import java.time.Instant;
import java.util.UUID;

public record StartSolvingResponse(
        UUID alarmInstanceId,
        UUID attemptId,
        AlarmStatus status,
        ChallengeType challengeType,
        ChallengePayload payload,
        Instant startedAt,
        Instant lastActivityAt,
        long idleTimeoutSeconds
) {
}
