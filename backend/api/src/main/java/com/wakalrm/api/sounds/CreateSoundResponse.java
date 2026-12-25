package com.wakalrm.api.sounds;

import java.time.Instant;
import java.util.UUID;

public record CreateSoundResponse(
        UUID id,
        UUID ownerId,
        String title,
        String mimeType,
        int durationSec,
        int fileSizeBytes,
        Instant createdAt,
        String uploadUrl,
        Instant uploadUrlExpiresAt,
        String requiredContentType
) {
}
