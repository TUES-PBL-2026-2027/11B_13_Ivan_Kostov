package com.wakalrm.core.challenge;

import java.util.List;
import java.util.Objects;

/**
 * Pattern recall payload containing the target sequence to remember and the selectable palette.
 */
public record MemorySequencePayload(
        List<String> sequence,
        List<String> palette
) implements ChallengePayload {

    public MemorySequencePayload {
        Objects.requireNonNull(sequence, "sequence must not be null");
        Objects.requireNonNull(palette, "palette must not be null");
        if (sequence.isEmpty()) {
            throw new IllegalArgumentException("sequence must not be empty");
        }
        if (palette.isEmpty()) {
            throw new IllegalArgumentException("palette must not be empty");
        }
        sequence = List.copyOf(sequence);
        palette = List.copyOf(palette);
    }

    @Override
    public ChallengeType type() {
        return ChallengeType.MEMORY_SEQUENCE;
    }
}
