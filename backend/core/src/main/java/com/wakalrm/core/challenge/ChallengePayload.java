package com.wakalrm.core.challenge;

/**
 * Sealed hierarchy representing the generated puzzle payload for each wake-up challenge type.
 */
public sealed interface ChallengePayload
        permits QuickMathPayload, MiniSudokuPayload, MemorySequencePayload {

    ChallengeType type();
}
