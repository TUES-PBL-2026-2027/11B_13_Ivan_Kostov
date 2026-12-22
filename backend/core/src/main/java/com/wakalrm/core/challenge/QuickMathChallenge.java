package com.wakalrm.core.challenge;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * Generates and verifies 3 quick mental arithmetic problems (+, -, *).
 */
public final class QuickMathChallenge implements WakeUpChallenge {

    public static final int DEFAULT_QUESTION_COUNT = 3;
    private static final String[] OPERATORS = {"+", "-", "*"};

    private final RandomGenerator random;
    private final int questionCount;

    public QuickMathChallenge() {
        this(new SecureRandom(), DEFAULT_QUESTION_COUNT);
    }

    public QuickMathChallenge(RandomGenerator random) {
        this(random, DEFAULT_QUESTION_COUNT);
    }

    public QuickMathChallenge(RandomGenerator random, int questionCount) {
        this.random = Objects.requireNonNull(random, "random must not be null");
        if (questionCount <= 0) {
            throw new IllegalArgumentException("questionCount must be positive");
        }
        this.questionCount = questionCount;
    }

    @Override
    public ChallengeType getType() {
        return ChallengeType.QUICK_MATH;
    }

    @Override
    public QuickMathPayload generate() {
        List<QuickMathQuestion> questions = new ArrayList<>(questionCount);
        for (int i = 0; i < questionCount; i++) {
            String op = OPERATORS[random.nextInt(OPERATORS.length)];
            questions.add(generateQuestion(op));
        }
        return new QuickMathPayload(questions);
    }

    private QuickMathQuestion generateQuestion(String operator) {
        return switch (operator) {
            case "+" -> new QuickMathQuestion(random.nextInt(5, 31), "+", random.nextInt(5, 31));
            case "-" -> {
                int a = random.nextInt(5, 36);
                int b = random.nextInt(3, 31);
                yield new QuickMathQuestion(Math.max(a, b), "-", Math.min(a, b));
            }
            case "*" -> new QuickMathQuestion(random.nextInt(2, 10), "*", random.nextInt(2, 10));
            default -> throw new IllegalStateException("Unexpected operator: " + operator);
        };
    }

    @Override
    public boolean verify(ChallengePayload payload, ChallengeAnswer answer) {
        if (!(payload instanceof QuickMathPayload mathPayload) || !(answer instanceof QuickMathAnswer mathAnswer)) {
            return false;
        }
        List<QuickMathQuestion> questions = mathPayload.questions();
        List<Integer> submitted = mathAnswer.answers();
        if (questions.size() != submitted.size()) {
            return false;
        }
        for (int i = 0; i < questions.size(); i++) {
            Integer value = submitted.get(i);
            if (value == null || value != questions.get(i).evaluate()) {
                return false;
            }
        }
        return true;
    }
}
