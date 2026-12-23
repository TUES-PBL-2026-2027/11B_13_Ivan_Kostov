package com.wakalrm.api.challenges;

import com.wakalrm.core.alarm.AlarmStatus;

import java.time.Instant;
import java.util.UUID;

public record AlarmInstanceDetailResponse(
        UUID id,
        UUID alarmId,
        UUID groupId,
        UUID userId,
        String username,
        Instant scheduledFor,
        AlarmStatus status,
        Instant ringStartedAt,
        Instant oversleepStartedAt,
        Instant lastActivityAt,
        Instant wokenUpAt,
        ActiveChallengeResponse activeChallenge
) {
}
