package com.wakalrm.core.challenge;

import java.security.SecureRandom;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * Factory Pattern for selecting a {@link WakeUpChallenge} strategy by type or randomly.
 */
public final class ChallengeFactory {

    private final Map<ChallengeType, WakeUpChallenge> strategies;
    private final List<ChallengeType> orderedTypes;
    private final RandomGenerator random;

    public ChallengeFactory(Collection<WakeUpChallenge> challenges, RandomGenerator random) {
        Objects.requireNonNull(challenges, "challenges must not be null");
        this.random = Objects.requireNonNull(random, "random must not be null");
        if (challenges.isEmpty()) {
            throw new IllegalArgumentException("ChallengeFactory requires at least one WakeUpChallenge");
        }

        EnumMap<ChallengeType, WakeUpChallenge> map = new EnumMap<>(ChallengeType.class);
        for (WakeUpChallenge challenge : challenges) {
            Objects.requireNonNull(challenge, "challenge must not be null");
            ChallengeType type = Objects.requireNonNull(challenge.getType(), "challenge type must not be null");
            if (map.put(type, challenge) != null) {
                throw new IllegalArgumentException("Duplicate WakeUpChallenge registered for type: " + type);
            }
        }
        this.strategies = Map.copyOf(map);
        this.orderedTypes = List.copyOf(map.keySet());
    }

    public static ChallengeFactory defaultFactory() {
        return withRandom(new SecureRandom());
    }

    public static ChallengeFactory withRandom(RandomGenerator random) {
        Objects.requireNonNull(random, "random must not be null");
        return new ChallengeFactory(
                List.of(
                        new QuickMathChallenge(random),
                        new MiniSudokuChallenge(random),
                        new MemorySequenceChallenge(random)
                ),
                random
        );
    }

    public WakeUpChallenge create(ChallengeType type) {
        Objects.requireNonNull(type, "type must not be null");
        WakeUpChallenge challenge = strategies.get(type);
        if (challenge == null) {
            throw new IllegalArgumentException("No WakeUpChallenge registered for type: " + type);
        }
        return challenge;
    }

    public WakeUpChallenge createRandom() {
        ChallengeType chosen = orderedTypes.get(random.nextInt(orderedTypes.size()));
        return strategies.get(chosen);
    }

    public Set<ChallengeType> supportedTypes() {
        return strategies.keySet();
    }
}
