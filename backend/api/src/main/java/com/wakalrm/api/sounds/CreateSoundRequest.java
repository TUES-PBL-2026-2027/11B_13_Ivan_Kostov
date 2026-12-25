package com.wakalrm.api.sounds;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateSoundRequest(
        @NotBlank(message = "Sound title is required")
        @Size(max = 80, message = "Sound title must be at most 80 characters")
        String title,

        @NotBlank(message = "MIME type is required")
        String mimeType,

        @NotNull(message = "durationSec is required")
        Integer durationSec,

        @NotNull(message = "fileSizeBytes is required")
        Integer fileSizeBytes
) {
}
