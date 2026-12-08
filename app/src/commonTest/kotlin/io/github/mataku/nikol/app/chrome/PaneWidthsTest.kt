package io.github.mataku.nikol.app.chrome

import kotlin.test.Test
import kotlin.test.assertEquals

class PaneWidthsTest {
  private val sidebar = Pane(240, SIDEBAR_WIDTHS)

  @Test
  fun aWidthStaysBetweenItsLimits() {
    assertEquals(listOf(180, 240, 400), listOf(100, 240, 900).map { sidebarWidth(it) })
  }

  @Test
  fun panesKeepWhatTheyWantWhenTheWindowHasRoom() {
    assertEquals(listOf(240, 360, 280), fitPanes(listOf(sidebar, Pane(360, 280..640), Pane(280, PANEL_LENS_WIDTHS)), window = 2000))
  }

  @Test
  fun aNarrowWindowNarrowsTheRightmostPaneFirstToLeaveTheTerminalItsMinimum() {
    val window = 240 + 300 + 280 + TERMINAL_MIN_WIDTH
    assertEquals(listOf(240, 300, 200), fitPanes(listOf(sidebar, Pane(300, 280..640), Pane(280, PANEL_LENS_WIDTHS)), window = window - 80))
  }

  @Test
  fun aWindowTooNarrowForAllKeepsEachPaneAtItsMinimum() {
    assertEquals(listOf(180, 200), fitPanes(listOf(sidebar, Pane(280, PANEL_LENS_WIDTHS)), window = 100))
  }

  @Test
  fun beforeTheWindowIsMeasuredPanesOnlyKeepTheirLimits() {
    assertEquals(listOf(400), fitPanes(listOf(Pane(900, SIDEBAR_WIDTHS)), window = null))
  }

  @Test
  fun aDragStopsWhereTheTerminalWouldGoUnderItsMinimum() {
    assertEquals(400, draggedWidth(450, SIDEBAR_WIDTHS, window = 2000, others = 280))
    assertEquals(300, draggedWidth(400, SIDEBAR_WIDTHS, window = 300 + 280 + TERMINAL_MIN_WIDTH, others = 280))
    assertEquals(180, draggedWidth(400, SIDEBAR_WIDTHS, window = 500, others = 280))
  }

  @Test
  fun aLensPaneNotOnScreenTakesNoWidth() {
    assertEquals(PaneSizes(240, 0, 280), PaneWants(240, side = null, panel = 280).sizes(window = 2000))
    assertEquals(PaneSizes(240, 360, 0), PaneWants(240, side = 360, panel = null).sizes(window = 2000))
  }

  // The user turned the sidebar lens off, so its column is gone and the terminal takes the width.
  @Test
  fun noSidebarTakesNoWidth() {
    assertEquals(PaneSizes(0, 0, 280), PaneWants(null, side = null, panel = 280).sizes(window = 2000))
  }

  @Test
  fun theSideLensGivesWayBeforeTheSidebarButAfterThePanel() {
    assertEquals(PaneSizes(240, 300, 200), PaneWants(240, side = 320, panel = 280).sizes(window = 240 + 300 + 200 + TERMINAL_MIN_WIDTH))
  }
}
