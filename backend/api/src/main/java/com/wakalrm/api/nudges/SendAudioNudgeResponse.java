package com.wakalrm.api.nudges;

import java.time.Instant;
import java.util.UUID;

public record SendAudioNudgeResponse(
        UUID nudgeId,
        UUID alarmInstanceId,
        UUID groupId,
        UUID targetUserId,
        String targetUsername,
        UUID senderUserId,
        String senderUsername,
        UUID soundId,
        String soundTitle,
        String mimeType,
        int durationSec,
        String playbackUrl,
        Instant playbackUrlExpiresAt,
        long cooldownSeconds,
        Instant sentAt
) {
}
