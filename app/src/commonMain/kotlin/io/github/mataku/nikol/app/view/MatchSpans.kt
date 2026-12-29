package io.github.mataku.nikol.app.view

import io.github.mataku.nikol.terminal.runtime.engine.FoundRange

/** Cells [from] up to [to], not included, of a viewport [row]. */
data class RowSpan(val row: Int, val from: Int, val to: Int)

/** The cells of [range] row by row; [cellsAt] is how many cells the character at a cell takes, 2 for a wide one. */
fun matchSpans(range: FoundRange, cols: Int, cellsAt: (row: Int, col: Int) -> Int = { _, _ -> 1 }): List<RowSpan> =
  (range.start.row..range.end.row).map { row ->
    val from = if (row == range.start.row) range.start.col else 0
    val to = if (row == range.end.row) range.end.col + cellsAt(row, range.end.col) else cols
    RowSpan(row, from, minOf(to, cols))
  }
