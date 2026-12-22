package com.wakalrm.core.challenge;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemorySequenceChallengeTest {

    @Test
    void generatesValidSequenceAndAcceptsExactOrCaseInsensitiveRecall() {
        MemorySequenceChallenge challenge = new MemorySequenceChallenge(new Random(123));
        assertEquals(ChallengeType.MEMORY_SEQUENCE, challenge.getType());

        MemorySequencePayload payload = challenge.generate();
        assertEquals(ChallengeType.MEMORY_SEQUENCE, payload.type());
        assertEquals(MemorySequenceChallenge.DEFAULT_SEQUENCE_LENGTH, payload.sequence().size());
        assertEquals(MemorySequenceChallenge.DEFAULT_PALETTE, payload.palette());
        for (String item : payload.sequence()) {
            assertTrue(payload.palette().contains(item));
        }

        // Exact match
        assertTrue(challenge.verify(payload, new MemorySequenceAnswer(payload.sequence())));

        // Lowercase with whitespace normalized
        List<String> lower = payload.sequence().stream().map(s -> " " + s.toLowerCase() + " ").toList();
        assertTrue(challenge.verify(payload, new MemorySequenceAnswer(lower)));
    }

    @Test
    void rejectsWrongOrderWrongLengthOrWrongType() {
        MemorySequenceChallenge challenge = new MemorySequenceChallenge(new Random(123));
        MemorySequencePayload payload = new MemorySequencePayload(
                List.of("RED", "BLUE", "GREEN", "YELLOW", "RED"),
                MemorySequenceChallenge.DEFAULT_PALETTE
        );

        List<String> swapped = new ArrayList<>(payload.sequence());
        swapped.set(0, "BLUE");
        swapped.set(1, "RED");
        assertFalse(challenge.verify(payload, new MemorySequenceAnswer(swapped)));

        assertFalse(challenge.verify(payload, new MemorySequenceAnswer(List.of("RED", "BLUE"))));
        assertFalse(challenge.verify(payload, new QuickMathAnswer(List.of(1, 2, 3))));
        assertFalse(challenge.verify(null, new MemorySequenceAnswer(payload.sequence())));
    }
}
