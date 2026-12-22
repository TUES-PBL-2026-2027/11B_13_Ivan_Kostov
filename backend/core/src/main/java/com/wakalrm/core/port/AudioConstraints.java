package com.wakalrm.core.port;

import com.wakalrm.core.exception.InvalidAudioException;

import java.util.Set;

/**
 * Domain validation rules for custom nudge audio clips, aligned with the PostgreSQL CHECK constraints.
 */
public final class AudioConstraints {

    public static final int MAX_DURATION_SECONDS = 10;
    public static final int MAX_FILE_SIZE_BYTES = 2 * 1024 * 1024; // 2 MiB (2,097,152 bytes)
    public static final Set<String> ALLOWED_MIME_TYPES = Set.of(
            "audio/mpeg",
            "audio/wav",
            "audio/ogg"
    );

    private AudioConstraints() {
    }

    public static void validateMetadata(String mimeType, int durationSeconds, int fileSizeBytes) {
        if (mimeType == null || !ALLOWED_MIME_TYPES.contains(mimeType)) {
            throw new InvalidAudioException(
                    "Unsupported audio MIME type '%s'; allowed types: %s".formatted(mimeType, ALLOWED_MIME_TYPES)
            );
        }
        if (durationSeconds <= 0 || durationSeconds > MAX_DURATION_SECONDS) {
            throw new InvalidAudioException(
                    "Audio duration must be between 1 and %d seconds (got %d)".formatted(MAX_DURATION_SECONDS, durationSeconds)
            );
        }
        if (fileSizeBytes <= 0 || fileSizeBytes > MAX_FILE_SIZE_BYTES) {
            throw new InvalidAudioException(
                    "Audio file size must be between 1 and %d bytes (got %d)".formatted(MAX_FILE_SIZE_BYTES, fileSizeBytes)
            );
        }
    }
}
