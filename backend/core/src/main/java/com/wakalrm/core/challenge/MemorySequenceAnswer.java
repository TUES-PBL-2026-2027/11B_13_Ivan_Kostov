package com.wakalrm.core.challenge;

import java.util.List;
import java.util.Objects;

/**
 * User's recalled sequence submitted for a MemorySequence challenge.
 */
public record MemorySequenceAnswer(List<String> sequence) implements ChallengeAnswer {

    public MemorySequenceAnswer {
        Objects.requireNonNull(sequence, "sequence must not be null");
        sequence = List.copyOf(sequence);
    }

    @Override
    public ChallengeType type() {
        return ChallengeType.MEMORY_SEQUENCE;
    }
}
