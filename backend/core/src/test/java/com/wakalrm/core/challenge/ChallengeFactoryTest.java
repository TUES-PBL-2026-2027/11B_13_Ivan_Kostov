package com.wakalrm.core.challenge;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChallengeFactoryTest {

    @Test
    void defaultFactoryProvidesAllThreeChallenges() {
        ChallengeFactory factory = ChallengeFactory.withRandom(new Random(42));

        assertEquals(EnumSet.allOf(ChallengeType.class), factory.supportedTypes());
        assertInstanceOf(QuickMathChallenge.class, factory.create(ChallengeType.QUICK_MATH));
        assertInstanceOf(MiniSudokuChallenge.class, factory.create(ChallengeType.MINI_SUDOKU));
        assertInstanceOf(MemorySequenceChallenge.class, factory.create(ChallengeType.MEMORY_SEQUENCE));

        Set<ChallengeType> seen = EnumSet.noneOf(ChallengeType.class);
        for (int i = 0; i < 30; i++) {
            seen.add(factory.createRandom().getType());
        }
        assertEquals(EnumSet.allOf(ChallengeType.class), seen);
    }

    @Test
    void rejectsDuplicateOrMissingRegistrations() {
        Random random = new Random(1);
        assertThrows(IllegalArgumentException.class, () -> new ChallengeFactory(List.of(), random));

        assertThrows(IllegalArgumentException.class, () -> new ChallengeFactory(
                List.of(new QuickMathChallenge(random), new QuickMathChallenge(random)),
                random
        ));

        ChallengeFactory mathOnly = new ChallengeFactory(List.of(new QuickMathChallenge(random)), random);
        assertTrue(mathOnly.supportedTypes().contains(ChallengeType.QUICK_MATH));
        assertThrows(IllegalArgumentException.class, () -> mathOnly.create(ChallengeType.MINI_SUDOKU));
    }
}
