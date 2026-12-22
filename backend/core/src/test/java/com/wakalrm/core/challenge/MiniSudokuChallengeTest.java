package com.wakalrm.core.challenge;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MiniSudokuChallengeTest {

    @Test
    void generatedPuzzlesAre4x4WithUniqueSolutionAcceptedByVerify() {
        for (int seed = 1; seed <= 25; seed++) {
            MiniSudokuChallenge challenge = new MiniSudokuChallenge(new Random(seed));
            assertEquals(ChallengeType.MINI_SUDOKU, challenge.getType());

            MiniSudokuPayload payload = challenge.generate();
            assertEquals(ChallengeType.MINI_SUDOKU, payload.type());
            assertEquals(4, payload.puzzle().size());

            int[][] grid = toMatrix(payload.puzzle());
            int blanks = 0;
            for (int[] row : grid) {
                for (int cell : row) {
                    assertTrue(cell >= 0 && cell <= 4);
                    if (cell == 0) {
                        blanks++;
                    }
                }
            }
            assertTrue(blanks >= 1, "Puzzle must have at least one blank cell");
            assertEquals(1, MiniSudokuChallenge.countSolutions(copy(grid), 2), "Puzzle must have a unique solution");

            List<List<Integer>> solution = solve(grid);
            assertNotNull(solution);
            assertTrue(challenge.verify(payload, new MiniSudokuAnswer(solution)));
        }
    }

    @Test
    void rejectsInvalidGridsAndTamperedClues() {
        MiniSudokuChallenge challenge = new MiniSudokuChallenge(new Random(7));
        MiniSudokuPayload payload = new MiniSudokuPayload(List.of(
                List.of(1, 2, 0, 4),
                List.of(3, 0, 1, 2),
                List.of(0, 1, 4, 3),
                List.of(4, 3, 2, 0)
        ));

        // Valid solution
        MiniSudokuAnswer valid = new MiniSudokuAnswer(List.of(
                List.of(1, 2, 3, 4),
                List.of(3, 4, 1, 2),
                List.of(2, 1, 4, 3),
                List.of(4, 3, 2, 1)
        ));
        assertTrue(challenge.verify(payload, valid));

        // Duplicate in row/column
        MiniSudokuAnswer duplicate = new MiniSudokuAnswer(List.of(
                List.of(1, 2, 4, 4),
                List.of(3, 4, 1, 2),
                List.of(2, 1, 4, 3),
                List.of(4, 3, 2, 1)
        ));
        assertFalse(challenge.verify(payload, duplicate));

        // Valid 4x4 Sudoku, but tampers with given clues!
        MiniSudokuAnswer tamperedClues = new MiniSudokuAnswer(List.of(
                List.of(2, 1, 4, 3),
                List.of(4, 3, 2, 1),
                List.of(1, 2, 3, 4),
                List.of(3, 4, 1, 2)
        ));
        assertFalse(challenge.verify(payload, tamperedClues));

        // Contains 0 (incomplete) or out-of-range digit
        MiniSudokuAnswer incomplete = new MiniSudokuAnswer(List.of(
                List.of(1, 2, 0, 4),
                List.of(3, 4, 1, 2),
                List.of(2, 1, 4, 3),
                List.of(4, 3, 2, 1)
        ));
        assertFalse(challenge.verify(payload, incomplete));

        // Wrong dimensions
        MiniSudokuAnswer wrongSize = new MiniSudokuAnswer(List.of(List.of(1, 2, 3, 4)));
        assertFalse(challenge.verify(payload, wrongSize));

        // Wrong answer type
        assertFalse(challenge.verify(payload, new QuickMathAnswer(List.of(1, 2, 3))));
    }

    private static int[][] toMatrix(List<List<Integer>> list) {
        int[][] m = new int[4][4];
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 4; c++) {
                m[r][c] = list.get(r).get(c);
            }
        }
        return m;
    }

    private static int[][] copy(int[][] m) {
        int[][] out = new int[4][4];
        for (int r = 0; r < 4; r++) {
            System.arraycopy(m[r], 0, out[r], 0, 4);
        }
        return out;
    }

    private static List<List<Integer>> solve(int[][] grid) {
        int[][] working = copy(grid);
        if (!backtrack(working)) {
            return null;
        }
        List<List<Integer>> result = new ArrayList<>(4);
        for (int r = 0; r < 4; r++) {
            List<Integer> row = new ArrayList<>(4);
            for (int c = 0; c < 4; c++) {
                row.add(working[r][c]);
            }
            result.add(List.copyOf(row));
        }
        return List.copyOf(result);
    }

    private static boolean backtrack(int[][] grid) {
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 4; c++) {
                if (grid[r][c] == 0) {
                    for (int digit = 1; digit <= 4; digit++) {
                        if (isLegal(grid, r, c, digit)) {
                            grid[r][c] = digit;
                            if (backtrack(grid)) {
                                return true;
                            }
                            grid[r][c] = 0;
                        }
                    }
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isLegal(int[][] grid, int row, int col, int digit) {
        for (int i = 0; i < 4; i++) {
            if (grid[row][i] == digit || grid[i][col] == digit) {
                return false;
            }
        }
        int br = (row / 2) * 2;
        int bc = (col / 2) * 2;
        for (int r = br; r < br + 2; r++) {
            for (int c = bc; c < bc + 2; c++) {
                if (grid[r][c] == digit) {
                    return false;
                }
            }
        }
        return true;
    }
}
