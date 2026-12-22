package com.wakalrm.core.challenge;

import java.util.List;
import java.util.Objects;

public record QuickMathPayload(List<QuickMathQuestion> questions) implements ChallengePayload {

    public QuickMathPayload {
        Objects.requireNonNull(questions, "questions must not be null");
        if (questions.isEmpty()) {
            throw new IllegalArgumentException("questions must not be empty");
        }
        questions = List.copyOf(questions);
    }

    @Override
    public ChallengeType type() {
        return ChallengeType.QUICK_MATH;
    }
}
