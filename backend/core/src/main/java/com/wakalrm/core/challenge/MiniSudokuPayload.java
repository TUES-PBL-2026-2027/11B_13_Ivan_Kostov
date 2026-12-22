package com.wakalrm.core.challenge;

import java.util.List;
import java.util.Objects;

/**
 * 4x4 Mini-Sudoku puzzle payload where 0 represents an empty cell and 1..4 represent given clues.
 */
public record MiniSudokuPayload(List<List<Integer>> puzzle) implements ChallengePayload {

    public static final int GRID_SIZE = 4;

    public MiniSudokuPayload {
        Objects.requireNonNull(puzzle, "puzzle must not be null");
        if (puzzle.size() != GRID_SIZE) {
            throw new IllegalArgumentException("Mini-Sudoku puzzle must have 4 rows");
        }
        puzzle = puzzle.stream()
                .map(row -> {
                    Objects.requireNonNull(row, "puzzle row must not be null");
                    if (row.size() != GRID_SIZE) {
                        throw new IllegalArgumentException("Each Mini-Sudoku row must have 4 columns");
                    }
                    for (Integer cell : row) {
                        if (cell == null || cell < 0 || cell > GRID_SIZE) {
                            throw new IllegalArgumentException("Mini-Sudoku puzzle cells must be in range 0..4");
                        }
                    }
                    return List.copyOf(row);
                })
                .toList();
    }

    @Override
    public ChallengeType type() {
        return ChallengeType.MINI_SUDOKU;
    }
}
