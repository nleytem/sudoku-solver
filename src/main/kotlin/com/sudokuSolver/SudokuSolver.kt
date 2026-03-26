package com.sudokuSolver

object SudokuSolver {
    /**
     * Solves the Sudoku grid in-place using backtracking.
     * @return true if solved, false if unsolvable
     */
    fun solve(grid: Array<IntArray>): Boolean {
        for (row in 0 until 9) {
            for (col in 0 until 9) {
                if (grid[row][col] == 0) {
                    for (num in 1..9) {
                        if (isValid(grid, row, col, num)) {
                            grid[row][col] = num
                            if (solve(grid)) {
                                return true
                            }
                            grid[row][col] = 0 // Backtrack
                        }
                    }
                    return false // No valid number found for this cell
                }
            }
        }
        return true // All cells filled
    }

    fun isValid(
        grid: Array<IntArray>,
        row: Int,
        col: Int,
        num: Int,
    ): Boolean {
        // Check row
        for (x in 0 until 9) {
            if (grid[row][x] == num) return false
        }

        // Check column
        for (x in 0 until 9) {
            if (grid[x][col] == num) return false
        }

        // Check 3x3 grid
        val startRow = row - row % 3
        val startCol = col - col % 3
        for (i in 0 until 3) {
            for (j in 0 until 3) {
                if (grid[i + startRow][j + startCol] == num) return false
            }
        }

        return true
    }
}
