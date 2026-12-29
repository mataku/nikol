package io.github.mataku.nikol.app.view

import io.github.mataku.nikol.terminal.runtime.GridSize
import kotlin.test.Test
import kotlin.test.assertEquals

class CellMetricsTest {
  private val cells = CellMetrics(width = 8.4f, height = 17f, inset = 8f)

  @Test
  fun theInsetIsNotPartOfTheGrid() {
    val point = cells.pointAt(cells.inset + 1, cells.inset + 1)
    assertEquals(0 to 0, point.col to point.row)
  }

  @Test
  fun pixelsAreCountedInWholeCellsAsTheEngineSeesThem() {
    val point = cells.pointAt(cells.inset + cells.width * 2.5f, cells.inset + cells.height * 1.5f)
    assertEquals(2 to 1, point.col to point.row)
    assertEquals(8 * 2.5, point.x, 0.01)
  }

  @Test
  fun aboveTheGridIsANegativeRow() {
    val point = cells.pointAt(cells.inset, 0f)
    assertEquals(-1, point.row)
  }

  @Test
  fun theGridIsWhatFitsInsideTheInset() {
    assertEquals(GridSize(93, 22), cells.gridFor(800, 400))
  }

  @Test
  fun theGridIsNeverSmallerThanTwoByTwo() {
    assertEquals(GridSize(2, 2), cells.gridFor(10, 10))
  }

  @Test
  fun theImeRectangleCoversTheCursorCell() {
    assertEquals(CellRect(8f + 3 * 8.4f, 8f + 2 * 17f, 8.4f, 17f), cells.cellRect(3, 2))
  }
}
