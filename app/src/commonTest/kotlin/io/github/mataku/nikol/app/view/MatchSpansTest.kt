package io.github.mataku.nikol.app.view

import io.github.mataku.nikol.terminal.runtime.engine.FoundRange
import io.github.mataku.nikol.terminal.runtime.engine.GridCell
import kotlin.test.Test
import kotlin.test.assertEquals

class MatchSpansTest {
  private fun range(startCol: Int, startRow: Int, endCol: Int, endRow: Int) = FoundRange(GridCell(startCol, startRow), GridCell(endCol, endRow))

  @Test
  fun aMatchInOneRowCoversItsCellsWithBothEnds() =
    assertEquals(listOf(RowSpan(2, 4, 7)), matchSpans(range(4, 2, 6, 2), cols = 20))

  @Test
  fun aMatchRunningOntoLaterRowsIsSplitByRow() =
    assertEquals(
      listOf(RowSpan(0, 18, 20), RowSpan(1, 0, 20), RowSpan(2, 0, 2)),
      matchSpans(range(18, 0, 1, 2), cols = 20),
    )

  @Test
  fun aWideCharacterAtTheEndCoversBothItsCells() =
    assertEquals(listOf(RowSpan(0, 2, 6)), matchSpans(range(2, 0, 4, 0), cols = 20) { _, col -> if (col == 4) 2 else 1 })

  @Test
  fun anEndPastTheLastColumnStopsAtTheEdge() =
    assertEquals(listOf(RowSpan(0, 18, 20)), matchSpans(range(18, 0, 19, 0), cols = 20) { _, _ -> 2 })
}
