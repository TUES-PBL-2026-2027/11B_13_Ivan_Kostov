package com.wakalrm.core.challenge;

import java.util.Objects;

/**
 * Single arithmetic expression inside a QuickMath wake-up challenge.
 */
public record QuickMathQuestion(int left, String operator, int right) {

    public QuickMathQuestion {
        Objects.requireNonNull(operator, "operator must not be null");
        if (!operator.equals("+") && !operator.equals("-") && !operator.equals("*")) {
            throw new IllegalArgumentException("Unsupported arithmetic operator: " + operator);
        }
    }

    public int evaluate() {
        return switch (operator) {
            case "+" -> left + right;
            case "-" -> left - right;
            case "*" -> left * right;
            default -> throw new IllegalStateException("Unsupported operator: " + operator);
        };
    }

    public String formattedExpression() {
        return left + " " + operator + " " + right;
    }
}
