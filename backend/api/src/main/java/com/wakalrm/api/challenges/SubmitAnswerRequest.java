package com.wakalrm.api.challenges;

import com.wakalrm.core.challenge.ChallengeType;

import java.util.List;

/**
 * Polymorphic-friendly answer payload for all three wake-up puzzle types:
 * <ul>
 *   <li>{@code QUICK_MATH}: populate {@code answers}</li>
 *   <li>{@code MINI_SUDOKU}: populate {@code grid}</li>
 *   <li>{@code MEMORY_SEQUENCE}: populate {@code sequence}</li>
 * </ul>
 */
public record SubmitAnswerRequest(
        ChallengeType challengeType,
        List<Integer> answers,
        List<List<Integer>> grid,
        List<String> sequence
) {
}
