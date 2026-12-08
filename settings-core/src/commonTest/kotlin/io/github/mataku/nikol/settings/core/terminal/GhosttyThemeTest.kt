package io.github.mataku.nikol.settings.core.terminal

import kotlin.test.Test
import kotlin.test.assertEquals

class GhosttyThemeTest {
  private val githubDarkDefault = """
    palette = 0=#484f58
    palette = 1=#ff7b72
    palette = 2=#3fb950
    palette = 3=#d29922
    palette = 4=#58a6ff
    palette = 5=#bc8cff
    palette = 6=#39c5cf
    palette = 7=#b1bac4
    palette = 8=#6e7681
    palette = 9=#ffa198
    palette = 10=#56d364
    palette = 11=#e3b341
    palette = 12=#79c0ff
    palette = 13=#d2a8ff
    palette = 14=#56d4dd
    palette = 15=#ffffff
    background = #0d1117
    foreground = #e6edf3
    cursor-color = #2f81f7
    cursor-text = #6fc1ff
    selection-background = #e6edf3
    selection-foreground = #0d1117
  """.trimIndent()

  @Test
  fun readsTheTerminalColors() {
    val parsed = parseGhosttyTheme(githubDarkDefault)
    assertEquals(emptyList(), parsed.badLines)
    val theme = parsed.theme
    assertEquals(0x0D1117, theme.background)
    assertEquals(0xE6EDF3, theme.foreground)
    assertEquals(0xE6EDF3, theme.composing)
    assertEquals(0x2F81F7, theme.cursor)
    assertEquals(0x6FC1FF, theme.cursorText)
    assertEquals(0x484F58, theme.ansi[0])
    assertEquals(0xFFFFFF, theme.ansi[15])
  }

  @Test
  fun takesAgentMarksFromThePaletteAndChromeFromTheBackground() {
    val theme = parseGhosttyTheme(githubDarkDefault).theme
    assertEquals(0xFF7B72, theme.agentMarks.blocked)
    assertEquals(0xBC8CFF, theme.agentMarks.error)
    assertEquals(0x58A6FF, theme.agentMarks.unread)
    assertEquals(0xD29922, theme.agentMarks.working)
    assertEquals(mix(0xE6EDF3, 0x0D1117, 0.5f), theme.agentMarks.idle)
    assertEquals(0x1A1E24, theme.chrome)
  }

  @Test
  fun nikolKeysOverrideTheDerivedColors() {
    val text = """
      background = #ffffff
      nikol-chrome = #eff2f5
      nikol-outline = #3dfff0
      nikol-accent = #ff2bd6
      nikol-accent-dim = #a3238a
      nikol-agent-blocked = #d1242f
      nikol-agent-error = #8250df
      nikol-agent-unread = #0969da
      nikol-agent-working = #9a6700
      nikol-agent-idle = #656d76
    """.trimIndent()
    val theme = parseGhosttyTheme(text).theme
    assertEquals(0xEFF2F5, theme.chrome)
    assertEquals(0x3DFFF0, theme.outline)
    assertEquals(0xFF2BD6, theme.accent)
    assertEquals(0xA3238A, theme.accentDim)
    assertEquals(AgentMarkColors(blocked = 0xD1242F, error = 0x8250DF, unread = 0x0969DA, working = 0x9A6700, idle = 0x656D76), theme.agentMarks)
  }

  @Test
  fun aThemeWithoutAnOutlineKeepsTheDerivedBorders() {
    assertEquals(null, parseGhosttyTheme("background = #ffffff").theme.outline)
    assertEquals(null, parseGhosttyTheme("background = #ffffff").theme.accent)
    assertEquals(null, parseGhosttyTheme("background = #ffffff").theme.accentDim)
  }

  @Test
  fun fillsWhatTheFileLeavesOutFromTheDefault() {
    val theme = parseGhosttyTheme("palette = 1=#112233").theme
    assertEquals(Theme.DEFAULT.background, theme.background)
    assertEquals(Theme.DEFAULT.foreground, theme.foreground)
    assertEquals(Theme.DEFAULT.foreground, theme.cursor)
    assertEquals(Theme.DEFAULT.background, theme.cursorText)
    assertEquals(0x112233, theme.ansi[1])
    assertEquals(Theme.DEFAULT.ansi[2], theme.ansi[2])
  }

  @Test
  fun overridesColorsAboveTheFirstSixteen() {
    val theme = parseGhosttyTheme("palette = 200=#010203").theme
    assertEquals(0x010203, theme.palette()[200])
    assertEquals(Theme.DEFAULT.palette()[201], theme.palette()[201])
  }

  @Test
  fun skipsCommentsBlankLinesAndOtherSettings() {
    val text = """
      # a theme

      font-family = Menlo
      window-padding-x = 4
      background=0d1117
    """.trimIndent()
    val parsed = parseGhosttyTheme(text)
    assertEquals(emptyList(), parsed.badLines)
    assertEquals(0x0D1117, parsed.theme.background)
  }

  @Test
  fun reportsTheLinesItCannotUse() {
    val text = """
      background = red
      palette = 16
      palette = 256=#000000
      foreground = #e6edf3
      not a setting
      nikol-chrome = #12345
    """.trimIndent()
    val parsed = parseGhosttyTheme(text)
    assertEquals(listOf(1, 2, 3, 5, 6), parsed.badLines)
    assertEquals(Theme.DEFAULT.background, parsed.theme.background)
    assertEquals(0xE6EDF3, parsed.theme.foreground)
  }
}
