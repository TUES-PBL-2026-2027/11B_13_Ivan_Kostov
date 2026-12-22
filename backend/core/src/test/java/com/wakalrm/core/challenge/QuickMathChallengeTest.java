package com.wakalrm.core.challenge;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuickMathChallengeTest {

    @Test
    void generatesThreeNonNegativeQuestionsAndAcceptsCorrectAnswers() {
        QuickMathChallenge challenge = new QuickMathChallenge(new Random(42));
        assertEquals(ChallengeType.QUICK_MATH, challenge.getType());

        for (int round = 0; round < 20; round++) {
            QuickMathPayload payload = challenge.generate();
            assertEquals(ChallengeType.QUICK_MATH, payload.type());
            assertEquals(QuickMathChallenge.DEFAULT_QUESTION_COUNT, payload.questions().size());

            List<Integer> expectedAnswers = payload.questions().stream()
                    .map(q -> {
                        int result = q.evaluate();
                        assertTrue(result >= 0, "Expected non-negative result for " + q.formattedExpression());
                        return result;
                    })
                    .toList();

            assertTrue(challenge.verify(payload, new QuickMathAnswer(expectedAnswers)));
        }
    }

    @Test
    void rejectsWrongAnswerWrongLengthOrMismatchedTypes() {
        QuickMathChallenge challenge = new QuickMathChallenge(new Random(99));
        QuickMathPayload payload = challenge.generate();
        List<Integer> correct = payload.questions().stream().map(QuickMathQuestion::evaluate).toList();

        List<Integer> wrongLast = List.of(correct.get(0), correct.get(1), correct.get(2) + 1);
        assertFalse(challenge.verify(payload, new QuickMathAnswer(wrongLast)));

        List<Integer> tooShort = List.of(correct.get(0), correct.get(1));
        assertFalse(challenge.verify(payload, new QuickMathAnswer(tooShort)));

        MemorySequenceAnswer wrongAnswerType = new MemorySequenceAnswer(List.of("RED", "BLUE", "GREEN"));
        assertFalse(challenge.verify(payload, wrongAnswerType));

        MemorySequencePayload wrongPayloadType = new MemorySequencePayload(
                List.of("RED", "BLUE", "GREEN"),
                MemorySequenceChallenge.DEFAULT_PALETTE
        );
        assertFalse(challenge.verify(wrongPayloadType, new QuickMathAnswer(correct)));
        assertFalse(challenge.verify(null, new QuickMathAnswer(correct)));
        assertFalse(challenge.verify(payload, null));
    }
}
