package io.github.mataku.nikol.ui.core.mac

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals

class ContextMenuPositionTest {
  private val window = IntSize(800, 600)
  private val menu = IntSize(160, 80)

  @Test
  fun theMenuOpensBelowAndRightOfThePointer() = assertEquals(IntOffset(100, 50), contextMenuPosition(IntOffset(100, 50), window, menu))

  @Test
  fun nearTheBottomItOpensAbove() = assertEquals(IntOffset(100, 500), contextMenuPosition(IntOffset(100, 580), window, menu))

  @Test
  fun nearTheRightEdgeItOpensLeft() = assertEquals(IntOffset(630, 50), contextMenuPosition(IntOffset(790, 50), window, menu))

  @Test
  fun aMenuTallerThanTheRoomStaysInsideTheWindow() =
    assertEquals(IntOffset(100, 0), contextMenuPosition(IntOffset(100, 40), IntSize(800, 100), IntSize(160, 120)))
}
