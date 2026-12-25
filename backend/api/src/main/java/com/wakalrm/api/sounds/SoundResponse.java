package com.wakalrm.api.sounds;

import java.time.Instant;
import java.util.UUID;

public record SoundResponse(
        UUID id,
        UUID ownerId,
        String title,
        String mimeType,
        int durationSec,
        int fileSizeBytes,
        Instant createdAt,
        String playbackUrl,
        Instant playbackUrlExpiresAt
) {
}
