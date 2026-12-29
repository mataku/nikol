package io.github.mataku.nikol.app.view

import io.github.mataku.nikol.terminal.runtime.engine.Scrollbar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScrollbarControlTest {
  private val rows = ArrayList<Long>()
  private var changes = 0
  private val control = ScrollbarControl(
    ScrollbarMetrics(stripWidth = 8f, thumbWidth = 4f, edgeGap = 4f, margin = 4f, minThumb = 20f),
    scrollTo = { rows += it },
    onChanged = { changes++ },
  ).also { it.resize(100, 108) }

  @Test
  fun withoutScrollbackThereIsNoBarAndThePointerPassesThrough() {
    control.update(Scrollbar(total = 5, offset = 0, length = 5))
    assertNull(control.thumb())
    assertFalse(control.owns(96f, 50f))
  }

  @Test
  fun scrolledIntoTheScrollbackTheThumbShowsWhereTheViewportIs() {
    control.update(Scrollbar(total = 20, offset = 0, length = 5))
    assertEquals(ThumbRect(left = 92f, top = 4f, width = 4f, height = 25f), control.thumb())
  }

  @Test
  fun atTheBottomTheThumbHidesUntilThePointerIsOverTheStrip() {
    control.update(Scrollbar(total = 20, offset = 15, length = 5))
    assertNull(control.thumb())
    assertTrue(control.owns(96f, 50f))
    control.hover(96f, 50f)
    assertEquals(ThumbRect(left = 92f, top = 79f, width = 4f, height = 25f), control.thumb())
    control.hover(50f, 50f)
    assertNull(control.thumb())
    assertEquals(2, changes)
  }

  @Test
  fun movingWithinTheStripReportsNoChange() {
    control.update(Scrollbar(total = 20, offset = 15, length = 5))
    control.hover(96f, 50f)
    control.hover(97f, 60f)
    assertEquals(1, changes)
  }

  @Test
  fun aLongScrollbackKeepsTheThumbAtItsShortestAndReachesTheEnd() {
    control.update(Scrollbar(total = 10_000, offset = 9_995, length = 5))
    control.hover(96f, 50f)
    assertEquals(ThumbRect(left = 92f, top = 84f, width = 4f, height = 20f), control.thumb())
  }

  @Test
  fun draggingTheThumbKeepsWhereItWasGrabbed() {
    control.update(Scrollbar(total = 20, offset = 0, length = 5))
    control.press(10f)
    control.drag(40f)
    assertEquals(listOf(6L), rows)
  }

  @Test
  fun movesWithinOneRowAskForNoScroll() {
    control.update(Scrollbar(total = 20, offset = 0, length = 5))
    control.press(10f)
    control.drag(40f)
    control.drag(41f)
    control.drag(42f)
    assertEquals(listOf(6L), rows)
  }

  @Test
  fun pressingTheTrackCentresTheThumbThere() {
    control.update(Scrollbar(total = 20, offset = 0, length = 5))
    control.press(66.5f)
    assertEquals(listOf(10L), rows)
  }

  @Test
  fun draggingPastEitherEndStopsAtTheScrollbackEnds() {
    control.update(Scrollbar(total = 20, offset = 5, length = 5))
    control.press(40f)
    control.drag(-500f)
    control.drag(500f)
    assertEquals(listOf(0L, 15L), rows)
  }

  @Test
  fun theThumbStaysWhileDraggedOutsideTheStripAndHidesAfterRelease() {
    control.update(Scrollbar(total = 20, offset = 15, length = 5))
    control.hover(96f, 90f)
    control.press(90f)
    control.hover(10f, 90f)
    assertTrue(control.dragging)
    assertEquals(79f, control.thumb()?.top)
    control.release()
    assertFalse(control.dragging)
    assertNull(control.thumb())
  }

  @Test
  fun aTinyViewHasNoBar() {
    control.resize(100, 20)
    control.update(Scrollbar(total = 20, offset = 0, length = 5))
    assertNull(control.thumb())
    assertFalse(control.owns(96f, 10f))
  }
}
