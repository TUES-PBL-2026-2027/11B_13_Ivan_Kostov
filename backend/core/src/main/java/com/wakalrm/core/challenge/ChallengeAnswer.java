package com.wakalrm.core.challenge;

/**
 * Sealed hierarchy representing a user's submitted answer for a wake-up challenge.
 */
public sealed interface ChallengeAnswer
        permits QuickMathAnswer, MiniSudokuAnswer, MemorySequenceAnswer {

    ChallengeType type();
}
