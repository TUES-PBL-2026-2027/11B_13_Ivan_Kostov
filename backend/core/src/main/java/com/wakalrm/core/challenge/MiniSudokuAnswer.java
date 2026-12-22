package com.wakalrm.core.challenge;

import java.util.List;
import java.util.Objects;

/**
 * User's submitted 4x4 grid answer for a Mini-Sudoku challenge.
 */
public record MiniSudokuAnswer(List<List<Integer>> grid) implements ChallengeAnswer {

    public MiniSudokuAnswer {
        Objects.requireNonNull(grid, "grid must not be null");
        grid = grid.stream()
                .map(row -> row == null ? List.<Integer>of() : List.copyOf(row))
                .toList();
    }

    @Override
    public ChallengeType type() {
        return ChallengeType.MINI_SUDOKU;
    }
}
