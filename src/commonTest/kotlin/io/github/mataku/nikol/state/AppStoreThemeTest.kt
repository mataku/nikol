package io.github.mataku.nikol.state

import io.github.mataku.nikol.settings.LoadedSettings
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SettingsCodec
import io.github.mataku.nikol.settings.SettingsLoad
import io.github.mataku.nikol.terminal.THEME_SYSTEM
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.terminal.ThemeProblem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class AppStoreThemeTest {
  private val host = FakeHost()
  private val files = HashMap<String, String>()
  private val reads = ArrayList<String>()
  private val saved = ArrayList<Settings>()
  private var store = storeWith(Settings())
  private val state get() = store.state.value

  private fun storeWith(settings: Settings) = AppStore(
    host,
    FakeClipboard(),
    LoadedSettings(settings, SettingsLoad.OK),
    { saved += it },
    themeFiles = { name -> reads += name; files[name] },
  ) {}

  @Test
  fun startsWithTheSavedThemeAndGivesItToTheTerminals() {
    store = storeWith(Settings(theme = "Light"))
    assertSame(Theme.LIGHT, state.theme)
    assertSame(Theme.LIGHT, host.themes.last())
  }

  @Test
  fun choosingAThemeSavesItAndChangesTheTerminals() {
    store.run(Command.SetTheme("Dark"))
    assertSame(Theme.DARK, state.theme)
    assertSame(Theme.DARK, host.themes.last())
    assertEquals("Dark", saved.last().theme)
    store.run(Command.SetTheme(null))
    assertSame(Theme.DEFAULT, state.theme)
    assertNull(saved.last().theme)
  }

  @Test
  fun systemFollowsTheAppearance() {
    store.run(Command.SystemAppearance(dark = false))
    store.run(Command.SetTheme(THEME_SYSTEM))
    assertSame(Theme.LIGHT, state.theme)
    store.run(Command.SystemAppearance(dark = true))
    assertSame(Theme.DARK, state.theme)
    assertSame(Theme.DARK, host.themes.last())
  }

  @Test
  fun theAppearanceLeavesOtherChoicesAlone() {
    files["Mine"] = "background = #102030"
    store.run(Command.SetTheme("Mine"))
    val themes = host.themes.size
    reads.clear()
    store.run(Command.SystemAppearance(dark = false))
    assertEquals(0x102030, state.theme.background)
    assertEquals(emptyList(), reads)
    assertEquals(themes, host.themes.size)
  }

  @Test
  fun aThemeFileIsReadAgainWhenChosenAgain() {
    files["Mine"] = "background = #102030"
    store.run(Command.SetTheme("Mine"))
    files["Mine"] = "background = #405060"
    store.run(Command.SetTheme("Mine"))
    assertEquals(0x405060, state.theme.background)
    assertEquals(0x405060, host.themes.last().background)
  }

  @Test
  fun aMissingThemeFileShowsTheDefaultAndKeepsTheChoice() {
    store.run(Command.SetTheme("Gone"))
    assertSame(Theme.DEFAULT, state.theme)
    assertEquals(ThemeProblem.Unreadable("Gone"), state.themeProblem)
    assertEquals("Gone", state.settings.theme)
    files["Gone"] = "background = #102030"
    store.run(Command.SetTheme("Gone"))
    assertNull(state.themeProblem)
  }

  @Test
  fun theThemeIsSavedAndReadBack() {
    val loaded = SettingsCodec.load(SettingsCodec.encode(Settings(theme = "Mine")))
    assertEquals("Mine", loaded.settings.theme)
    assertNull(SettingsCodec.load("{}").settings.theme)
    assertNull(SettingsCodec.load("""{"theme": "  "}""").settings.theme)
  }
}
