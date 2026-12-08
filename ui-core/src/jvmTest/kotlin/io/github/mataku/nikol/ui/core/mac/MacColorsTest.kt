package io.github.mataku.nikol.ui.core.mac

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.mataku.nikol.settings.core.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
    for (theme in listOf(Theme.NEON, Theme.LIGHT, Theme.DARK)) assertEquals(Color.White, MacColors.from(theme).onRowFill)
    assertEquals(Color.Black, MacColors.from(Theme(0xFFFFFF, 0x000000, 0x000000, 0, 0, 0, Theme.DEFAULT.ansi, Theme.DEFAULT.agentMarks, accent = 0x00E5FF)).onRowFill)
  }

  @Test
  fun aProminentButtonsTextStaysReadableOnABrightAccent() {
    assertEquals(Color.White, MacColors.from(Theme.DEFAULT).onAccent)
    assertEquals(Color.White, MacColors.from(Theme.NEON).onAccent)
    val lime = Theme(0xFFFFFF, 0x000000, 0x000000, 0, 0, 0, Theme.DEFAULT.ansi, Theme.DEFAULT.agentMarks, accent = 0xC0CA33)
    assertEquals(Color.Black, MacColors.from(lime).onAccent)
  }

  @Test
  fun aDarkAccentFillsRowsUnchanged() {
    for (theme in listOf(Theme.NEON, Theme.LIGHT, Theme.DARK)) {
      val colors = MacColors.from(theme)
      assertEquals(colors.accent, colors.rowFill)
    }
  }

  @Test
  fun theDefaultThemeKeepsMacOsBlue() {
    val colors = MacColors.from(Theme.DEFAULT)
    assertEquals(Color(0xFF0A84FF), colors.accent)
    assertEquals(Color(0xFF0A84FF), colors.rowFill)
    assertEquals(Color.White, colors.onRowFill)
  }

  @Test
  fun aBrightAccentStaysOnSmallPartsAndDimsOnRowsUnderBlackText() {
    val colors = MacColors.from(themeWith(accent = 0xC0CA33))
    assertEquals(Color(0xFFC0CA33), colors.accent)
    assertEquals(Color(0xFFC0CA33), colors.focusOutline)
    assertEquals(0.33f, colors.rowFill.luminance(), 0.005f)
    assertTrue(colors.rowFill.green > colors.rowFill.red && colors.rowFill.red > colors.rowFill.blue, "still a lime: ${colors.rowFill}")
    assertEquals(Color.Black, colors.onRowFill)
  }

  @Test
  fun aDimAccentFillsRowsAsWrittenWithTextThatFollowsIt() {
    val colors = MacColors.from(themeWith(accent = 0xC0CA33, accentDim = 0x5E6318))
    assertEquals(Color(0xFFC0CA33), colors.accent)
    assertEquals(Color(0xFF5E6318), colors.rowFill)
    assertEquals(Color.White, colors.onRowFill)
  }

  private fun themeWith(accent: Int, accentDim: Int? = null) = Theme(
    Theme.DEFAULT.foreground, Theme.DEFAULT.background, Theme.DEFAULT.chrome, 0, 0, 0, Theme.DEFAULT.ansi, Theme.DEFAULT.agentMarks, accent = accent, accentDim = accentDim,
  )

  @Test
  fun withoutAThemeOutlineTheBordersStayAsBefore() {
    val colors = MacColors.from(Theme.DEFAULT)
    assertEquals(colors.border, colors.outline)
    assertEquals(colors.accent, colors.focusOutline)
  }
}
