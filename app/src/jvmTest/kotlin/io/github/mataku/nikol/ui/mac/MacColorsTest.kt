package io.github.mataku.nikol.ui.mac

import androidx.compose.ui.graphics.Color
import io.github.mataku.nikol.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals

class MacColorsTest {
  @Test
  fun aThemeOutlineColorsTheBorders() {
    val colors = MacColors.from(Theme.NEON)
    assertEquals(Color(0xFF00E5FF), colors.outline)
    assertEquals(Color(0xFF00E5FF), colors.focusOutline)
  }

  @Test
  fun aThemeAccentFillsWithTextThatStaysReadable() {
    assertEquals(Color(0xFFA3238A), MacColors.from(Theme.NEON).accent)
    for (theme in listOf(Theme.NEON, Theme.DEFAULT, Theme.LIGHT, Theme.DARK)) assertEquals(Color.White, MacColors.from(theme).onAccent)
    assertEquals(Color.Black, MacColors.from(Theme(0xFFFFFF, 0x000000, 0x000000, 0, 0, 0, Theme.DEFAULT.ansi, Theme.DEFAULT.agentMarks, accent = 0x00E5FF)).onAccent)
  }

  @Test
  fun withoutAThemeOutlineTheBordersStayAsBefore() {
    val colors = MacColors.from(Theme.DEFAULT)
    assertEquals(colors.border, colors.outline)
    assertEquals(colors.accent, colors.focusOutline)
  }
}
