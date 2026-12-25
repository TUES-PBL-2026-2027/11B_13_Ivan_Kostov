package com.wakalrm.core.realtime;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Payload attached to {@link GroupEventType#AUDIO_NUDGE_SENT} events carrying the
 * short-lived presigned playback URL and sender/sound metadata for immediate Android playback.
 */
public record AudioNudgePayload(
        UUID nudgeId,
        UUID senderUserId,
        String senderUsername,
        UUID soundId,
        String soundTitle,
        String mimeType,
        int durationSec,
        String playbackUrl,
        Instant playbackUrlExpiresAt
) {

    public AudioNudgePayload {
        Objects.requireNonNull(nudgeId, "nudgeId must not be null");
        Objects.requireNonNull(senderUserId, "senderUserId must not be null");
        Objects.requireNonNull(senderUsername, "senderUsername must not be null");
        Objects.requireNonNull(soundId, "soundId must not be null");
        Objects.requireNonNull(soundTitle, "soundTitle must not be null");
        Objects.requireNonNull(mimeType, "mimeType must not be null");
        if (durationSec <= 0) {
            throw new IllegalArgumentException("durationSec must be positive");
        }
        Objects.requireNonNull(playbackUrl, "playbackUrl must not be null");
        Objects.requireNonNull(playbackUrlExpiresAt, "playbackUrlExpiresAt must not be null");
    }
}
