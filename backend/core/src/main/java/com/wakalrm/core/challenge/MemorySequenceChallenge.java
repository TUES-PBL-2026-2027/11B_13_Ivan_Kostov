package com.wakalrm.core.challenge;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * Generates and verifies a short Simon-Says-style pattern recall sequence.
 */
public final class MemorySequenceChallenge implements WakeUpChallenge {

    public static final int DEFAULT_SEQUENCE_LENGTH = 5;
    public static final List<String> DEFAULT_PALETTE = List.of("RED", "BLUE", "GREEN", "YELLOW");

    private final RandomGenerator random;
    private final int sequenceLength;
    private final List<String> palette;

    public MemorySequenceChallenge() {
        this(new SecureRandom(), DEFAULT_SEQUENCE_LENGTH, DEFAULT_PALETTE);
    }

    public MemorySequenceChallenge(RandomGenerator random) {
        this(random, DEFAULT_SEQUENCE_LENGTH, DEFAULT_PALETTE);
    }

    public MemorySequenceChallenge(RandomGenerator random, int sequenceLength, List<String> palette) {
        this.random = Objects.requireNonNull(random, "random must not be null");
        Objects.requireNonNull(palette, "palette must not be null");
        if (sequenceLength < 3) {
            throw new IllegalArgumentException("sequenceLength must be at least 3");
        }
        if (palette.size() < 2) {
            throw new IllegalArgumentException("palette must contain at least 2 symbols");
        }
        this.sequenceLength = sequenceLength;
        this.palette = List.copyOf(palette);
    }

    @Override
    public ChallengeType getType() {
        return ChallengeType.MEMORY_SEQUENCE;
    }

    @Override
    public MemorySequencePayload generate() {
        List<String> sequence = new ArrayList<>(sequenceLength);
        for (int i = 0; i < sequenceLength; i++) {
            sequence.add(palette.get(random.nextInt(palette.size())));
        }
        return new MemorySequencePayload(sequence, palette);
    }

    @Override
    public boolean verify(ChallengePayload payload, ChallengeAnswer answer) {
        if (!(payload instanceof MemorySequencePayload memoryPayload)
                || !(answer instanceof MemorySequenceAnswer memoryAnswer)) {
            return false;
        }
        List<String> expected = memoryPayload.sequence();
        List<String> submitted = memoryAnswer.sequence();
        if (expected.size() != submitted.size()) {
            return false;
        }
        for (int i = 0; i < expected.size(); i++) {
            String exp = normalize(expected.get(i));
            String sub = normalize(submitted.get(i));
            if (exp == null || !exp.equals(sub)) {
                return false;
            }
        }
        return true;
    }

    private static String normalize(String token) {
        if (token == null) {
            return null;
        }
        return token.trim().toUpperCase(Locale.ROOT);
    }
}
