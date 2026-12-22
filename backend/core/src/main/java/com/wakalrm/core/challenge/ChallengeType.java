package com.wakalrm.core.challenge;

/**
 * Supported wake-up puzzle types, matching the PostgreSQL CHECK constraint in challenge_attempts.
 */
public enum ChallengeType {
    QUICK_MATH,
    MINI_SUDOKU,
    MEMORY_SEQUENCE
}
