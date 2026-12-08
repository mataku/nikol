package io.github.mataku.nikol.settings.core.terminal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class ThemeChoiceTest {
  private val noFiles: (String) -> String? = { error("read $it") }

  @Test
  fun noChoiceIsTheDefault() {
    assertSame(Theme.DEFAULT, resolveTheme(null, systemDark = false, noFiles).theme)
  }

  @Test
  fun lightAndDarkAreBuiltIn() {
    assertSame(Theme.LIGHT, resolveTheme("Light", systemDark = true, noFiles).theme)
    assertSame(Theme.DARK, resolveTheme("Dark", systemDark = false, noFiles).theme)
  }

  @Test
  fun neonIsBuiltInAndDark() {
    assertSame(Theme.NEON, resolveTheme("Neon", systemDark = false, noFiles).theme)
    assertEquals(true, Theme.NEON.isDark)
  }

  @Test
  fun systemFollowsTheAppearanceBetweenLightAndDark() {
    assertSame(Theme.DARK, resolveTheme("System", systemDark = true, noFiles).theme)
    assertSame(Theme.LIGHT, resolveTheme("System", systemDark = false, noFiles).theme)
  }

  @Test
  fun anotherNameIsReadFromItsFile() {
    val resolved = resolveTheme("Mine", systemDark = false) { name -> if (name == "Mine") "background = #102030" else null }
    assertEquals(0x102030, resolved.theme.background)
    assertNull(resolved.problem)
  }

  @Test
  fun aMissingFileFallsBackToTheDefault() {
    val resolved = resolveTheme("Gone", systemDark = false) { null }
    assertSame(Theme.DEFAULT, resolved.theme)
    assertEquals(ThemeProblem.Unreadable("Gone"), resolved.problem)
  }

  @Test
  fun badLinesAreReportedWithTheTheme() {
    val resolved = resolveTheme("Mine", systemDark = false) { "background = #102030\nbackground = blue" }
    assertEquals(0x102030, resolved.theme.background)
    assertEquals(ThemeProblem.BadLines("Mine", listOf(2)), resolved.problem)
  }

  @Test
  fun builtInNamesAreNotRead() {
    for (name in BUILTIN_THEMES) resolveTheme(name, systemDark = false, noFiles)
  }

  @Test
  fun lightAndDarkThemesKnowTheirShade() {
    assertEquals(true, Theme.DARK.isDark)
    assertEquals(true, Theme.DEFAULT.isDark)
    assertEquals(false, Theme.LIGHT.isDark)
  }
}
