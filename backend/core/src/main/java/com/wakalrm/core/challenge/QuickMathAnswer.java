package com.wakalrm.core.challenge;

import java.util.List;
import java.util.Objects;

public record QuickMathAnswer(List<Integer> answers) implements ChallengeAnswer {

    public QuickMathAnswer {
        Objects.requireNonNull(answers, "answers must not be null");
        answers = List.copyOf(answers);
    }

    @Override
    public ChallengeType type() {
        return ChallengeType.QUICK_MATH;
    }
}
