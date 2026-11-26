package io.github.mataku.nikol.ui

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals

class PointerCellsTest {
  private val glyphs = Glyphs(14f)
  private val inset = 8f

  @Test
  fun theInsetIsNotPartOfTheGrid() {
    val point = glyphs.pointAt(Offset(inset + 1, inset + 1), inset)
    assertEquals(0 to 0, point.col to point.row)
  }

  @Test
  fun pixelsAreCountedInWholeCellsAsTheEngineSeesThem() {
    val point = glyphs.pointAt(Offset(inset + glyphs.cellWidth * 2.5f, inset + glyphs.cellHeight * 1.5f), inset)
    assertEquals(2 to 1, point.col to point.row)
    assertEquals(glyphs.cellWidth.toInt() * 2.5, point.x, 0.01)
  }

  @Test
  fun aboveTheGridIsANegativeRow() {
    val point = glyphs.pointAt(Offset(inset, 0f), inset)
    assertEquals(-1, point.row)
  }
}
