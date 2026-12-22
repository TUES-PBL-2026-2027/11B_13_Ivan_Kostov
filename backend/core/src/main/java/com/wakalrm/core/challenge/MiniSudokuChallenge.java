package com.wakalrm.core.challenge;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.random.RandomGenerator;

/**
 * Generates and verifies lightweight 4x4 Mini-Sudoku puzzles (2x2 subgrids, digits 1..4)
 * with guaranteed unique solutions.
 */
public final class MiniSudokuChallenge implements WakeUpChallenge {

    public static final int GRID_SIZE = 4;
    public static final int BOX_SIZE = 2;
    public static final int DEFAULT_BLANKS = 7;

    private static final int[][] BASE_SOLUTION = {
            {1, 2, 3, 4},
            {3, 4, 1, 2},
            {2, 1, 4, 3},
            {4, 3, 2, 1}
    };

    private final RandomGenerator random;
    private final int targetBlanks;

    public MiniSudokuChallenge() {
        this(new SecureRandom(), DEFAULT_BLANKS);
    }

    public MiniSudokuChallenge(RandomGenerator random) {
        this(random, DEFAULT_BLANKS);
    }

    public MiniSudokuChallenge(RandomGenerator random, int targetBlanks) {
        this.random = Objects.requireNonNull(random, "random must not be null");
        if (targetBlanks < 1 || targetBlanks > 12) {
            throw new IllegalArgumentException("targetBlanks must be between 1 and 12");
        }
        this.targetBlanks = targetBlanks;
    }

    @Override
    public ChallengeType getType() {
        return ChallengeType.MINI_SUDOKU;
    }

    @Override
    public MiniSudokuPayload generate() {
        int[][] grid = generateSolvedGrid();
        List<int[]> cells = new ArrayList<>(GRID_SIZE * GRID_SIZE);
        for (int r = 0; r < GRID_SIZE; r++) {
            for (int c = 0; c < GRID_SIZE; c++) {
                cells.add(new int[]{r, c});
            }
        }
        Collections.shuffle(cells, Random.from(random));

        int removed = 0;
        for (int[] cell : cells) {
            if (removed >= targetBlanks) {
                break;
            }
            int r = cell[0];
            int c = cell[1];
            int backup = grid[r][c];
            grid[r][c] = 0;

            if (countSolutions(copyGrid(grid), 2) == 1) {
                removed++;
            } else {
                grid[r][c] = backup;
            }
        }

        return new MiniSudokuPayload(toImmutableGrid(grid));
    }

    @Override
    public boolean verify(ChallengePayload payload, ChallengeAnswer answer) {
        if (!(payload instanceof MiniSudokuPayload sudokuPayload) || !(answer instanceof MiniSudokuAnswer sudokuAnswer)) {
            return false;
        }
        List<List<Integer>> clues = sudokuPayload.puzzle();
        List<List<Integer>> submitted = sudokuAnswer.grid();

        if (submitted.size() != GRID_SIZE) {
            return false;
        }

        int[][] grid = new int[GRID_SIZE][GRID_SIZE];
        for (int r = 0; r < GRID_SIZE; r++) {
            List<Integer> row = submitted.get(r);
            if (row.size() != GRID_SIZE) {
                return false;
            }
            for (int c = 0; c < GRID_SIZE; c++) {
                Integer value = row.get(c);
                if (value == null || value < 1 || value > GRID_SIZE) {
                    return false;
                }
                int clue = clues.get(r).get(c);
                if (clue != 0 && value != clue) {
                    return false;
                }
                grid[r][c] = value;
            }
        }

        return isValidCompleteGrid(grid);
    }

    private int[][] generateSolvedGrid() {
        int[] digitMap = {1, 2, 3, 4};
        shuffleArray(digitMap);

        int[][] grid = new int[GRID_SIZE][GRID_SIZE];
        for (int r = 0; r < GRID_SIZE; r++) {
            for (int c = 0; c < GRID_SIZE; c++) {
                grid[r][c] = digitMap[BASE_SOLUTION[r][c] - 1];
            }
        }

        // Swap rows within bands
        if (random.nextBoolean()) {
            swapRows(grid, 0, 1);
        }
        if (random.nextBoolean()) {
            swapRows(grid, 2, 3);
        }
        // Swap row bands
        if (random.nextBoolean()) {
            swapRows(grid, 0, 2);
            swapRows(grid, 1, 3);
        }
        // Swap columns within stacks
        if (random.nextBoolean()) {
            swapCols(grid, 0, 1);
        }
        if (random.nextBoolean()) {
            swapCols(grid, 2, 3);
        }
        // Swap column stacks
        if (random.nextBoolean()) {
            swapCols(grid, 0, 2);
            swapCols(grid, 1, 3);
        }
        // Random transpose
        if (random.nextBoolean()) {
            grid = transpose(grid);
        }
        return grid;
    }

    private void shuffleArray(int[] array) {
        for (int i = array.length - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int tmp = array[i];
            array[i] = array[j];
            array[j] = tmp;
        }
    }

    private static void swapRows(int[][] grid, int r1, int r2) {
        int[] tmp = grid[r1];
        grid[r1] = grid[r2];
        grid[r2] = tmp;
    }

    private static void swapCols(int[][] grid, int c1, int c2) {
        for (int r = 0; r < GRID_SIZE; r++) {
            int tmp = grid[r][c1];
            grid[r][c1] = grid[r][c2];
            grid[r][c2] = tmp;
        }
    }

    private static int[][] transpose(int[][] grid) {
        int[][] result = new int[GRID_SIZE][GRID_SIZE];
        for (int r = 0; r < GRID_SIZE; r++) {
            for (int c = 0; c < GRID_SIZE; c++) {
                result[c][r] = grid[r][c];
            }
        }
        return result;
    }

    private static int[][] copyGrid(int[][] grid) {
        int[][] copy = new int[GRID_SIZE][GRID_SIZE];
        for (int r = 0; r < GRID_SIZE; r++) {
            System.arraycopy(grid[r], 0, copy[r], 0, GRID_SIZE);
        }
        return copy;
    }

    private static List<List<Integer>> toImmutableGrid(int[][] grid) {
        List<List<Integer>> rows = new ArrayList<>(GRID_SIZE);
        for (int r = 0; r < GRID_SIZE; r++) {
            List<Integer> row = new ArrayList<>(GRID_SIZE);
            for (int c = 0; c < GRID_SIZE; c++) {
                row.add(grid[r][c]);
            }
            rows.add(List.copyOf(row));
        }
        return List.copyOf(rows);
    }

    static int countSolutions(int[][] grid, int limit) {
        for (int r = 0; r < GRID_SIZE; r++) {
            for (int c = 0; c < GRID_SIZE; c++) {
                if (grid[r][c] == 0) {
                    int count = 0;
                    for (int digit = 1; digit <= GRID_SIZE; digit++) {
                        if (canPlace(grid, r, c, digit)) {
                            grid[r][c] = digit;
                            count += countSolutions(grid, limit - count);
                            grid[r][c] = 0;
                            if (count >= limit) {
                                return count;
                            }
                        }
                    }
                    return count;
                }
            }
        }
        return 1;
    }

    private static boolean canPlace(int[][] grid, int row, int col, int digit) {
        for (int i = 0; i < GRID_SIZE; i++) {
            if (grid[row][i] == digit || grid[i][col] == digit) {
                return false;
            }
        }
        int boxRow = (row / BOX_SIZE) * BOX_SIZE;
        int boxCol = (col / BOX_SIZE) * BOX_SIZE;
        for (int r = boxRow; r < boxRow + BOX_SIZE; r++) {
            for (int c = boxCol; c < boxCol + BOX_SIZE; c++) {
                if (grid[r][c] == digit) {
                    return false;
                }
            }
        }
        return true;
    }

    static boolean isValidCompleteGrid(int[][] grid) {
        final int expectedMask = 0b11110; // bits 1..4 set

        for (int r = 0; r < GRID_SIZE; r++) {
            int rowMask = 0;
            int colMask = 0;
            for (int c = 0; c < GRID_SIZE; c++) {
                int rv = grid[r][c];
                int cv = grid[c][r];
                if (rv < 1 || rv > GRID_SIZE || cv < 1 || cv > GRID_SIZE) {
                    return false;
                }
                rowMask |= (1 << rv);
                colMask |= (1 << cv);
            }
            if (rowMask != expectedMask || colMask != expectedMask) {
                return false;
            }
        }

        for (int boxRow = 0; boxRow < GRID_SIZE; boxRow += BOX_SIZE) {
            for (int boxCol = 0; boxCol < GRID_SIZE; boxCol += BOX_SIZE) {
                int boxMask = 0;
                for (int r = boxRow; r < boxRow + BOX_SIZE; r++) {
                    for (int c = boxCol; c < boxCol + BOX_SIZE; c++) {
                        boxMask |= (1 << grid[r][c]);
                    }
                }
                if (boxMask != expectedMask) {
                    return false;
                }
            }
        }
        return true;
    }
}
