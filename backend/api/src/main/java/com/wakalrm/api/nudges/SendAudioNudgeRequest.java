package com.wakalrm.api.nudges;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record SendAudioNudgeRequest(
        @NotNull(message = "soundId is required")
        UUID soundId
) {
}
