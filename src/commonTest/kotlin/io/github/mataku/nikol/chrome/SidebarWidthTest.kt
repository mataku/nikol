package io.github.mataku.nikol.chrome

import kotlin.test.Test
import kotlin.test.assertEquals

class SidebarWidthTest {
  @Test
  fun aWidthStaysBetweenTheLimits() {
    assertEquals(listOf(180, 240, 400), listOf(100, 240, 900).map { sidebarWidth(it) })
  }

  @Test
  fun aNarrowWindowNarrowsTheSidebarToLeaveTheTerminalItsMinimum() {
    assertEquals(300, sidebarWidth(400, window = 300 + TERMINAL_MIN_WIDTH))
    assertEquals(400, sidebarWidth(400, window = 2000))
  }

  @Test
  fun aWindowTooNarrowForBothKeepsTheSidebarAtItsMinimum() {
    assertEquals(SIDEBAR_MIN_WIDTH, sidebarWidth(240, window = 200))
  }
}
