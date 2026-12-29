package io.github.mataku.nikol.terminal.runtime.server

import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.protocol.TerminalColors
import kotlin.test.Test
import kotlin.test.assertEquals

class ShadeTest {
  private fun colors(background: Int) = TerminalColors(0, background, 0, IntArray(TerminalColors.PALETTE_SIZE))

  @Test
  fun theServerTellsTheShadeFromTheBackgroundAsTheAppDoes() {
    val themes = listOf(Theme.DEFAULT, Theme.NEON, Theme.LIGHT, Theme.DARK)
    themes.forEach { assertEquals(it.isDark, colors(it.background).isDark, "background ${it.background.toString(16)}") }
    for (red in 0..255 step 15) for (green in 0..255 step 15) for (blue in 0..255 step 51) {
      val rgb = (red shl 16) or (green shl 8) or blue
      val base = Theme.DEFAULT
      val theme = Theme(base.foreground, rgb, base.chrome, base.cursor, base.cursorText, base.composing, base.ansi, base.agentMarks)
      assertEquals(theme.isDark, colors(rgb).isDark, "background ${rgb.toString(16)}")
    }
  }
}
