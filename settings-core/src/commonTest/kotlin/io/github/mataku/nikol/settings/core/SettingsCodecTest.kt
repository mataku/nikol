package io.github.mataku.nikol.settings.core

import io.github.mataku.nikol.settings.core.delegation.AgentDefinition
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import io.github.mataku.nikol.settings.core.sound.SoundRef
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SettingsCodecTest {
  @Test
  fun aMissingFileGivesTheDefaults() {
    assertEquals(LoadedSettings(Settings(), SettingsLoad.OK), SettingsCodec.load(null))
  }

  @Test
  fun quitKeepsProgramsOnlyWhileWorkspacesAreRestored() {
    assertTrue(Settings(keepProgramsOnQuit = true).keepsProgramsOnQuit)
    assertFalse(Settings(keepProgramsOnQuit = true, restoreWorkspaces = false).keepsProgramsOnQuit)
    assertFalse("keepsProgramsOnQuit" in SettingsCodec.encode(Settings(keepProgramsOnQuit = true)))
  }

  @Test
  fun readsTheTerminalFontCopyOnSelectAndRestoreWorkspaces() {
    val text = """{"fontFamily": "Cica", "fontSize": 16, "copyOnSelect": true, "restoreWorkspaces": false}"""
    assertEquals(LoadedSettings(Settings("Cica", 16, true, restoreWorkspaces = false), SettingsLoad.OK), SettingsCodec.load(text))
  }

  @Test
  fun waitingAgentsShowOnTheDockUnlessTurnedOff() {
    assertTrue(SettingsCodec.load("{}").settings.dockBadge.waitingAgents)
    val off = Settings(dockBadge = DockBadgeSettings(waitingAgents = false))
    assertEquals(LoadedSettings(off, SettingsLoad.OK), SettingsCodec.load(SettingsCodec.encode(off)))
  }

  @Test
  fun theLensesCountsShowOnTheDockUnlessTurnedOff() {
    assertTrue(SettingsCodec.load("{}").settings.dockBadge.lenses)
    val off = Settings(dockBadge = DockBadgeSettings(lenses = false))
    assertEquals(LoadedSettings(off, SettingsLoad.OK), SettingsCodec.load(SettingsCodec.encode(off)))
  }

  @Test
  fun theSidebarIsNestedUnlessSetToSplit() {
    assertEquals(SidebarLayout.NESTED, SettingsCodec.load("{}").settings.sidebar.layout)
    val split = Settings(sidebar = SidebarSettings(SidebarLayout.SPLIT))
    assertTrue("\"layout\": \"split\"" in SettingsCodec.encode(split))
    assertEquals(LoadedSettings(split, SettingsLoad.OK), SettingsCodec.load(SettingsCodec.encode(split)))
  }

  @Test
  fun workspacesAreInTheManualOrderUnlessSetToRecent() {
    assertEquals(WorkspaceOrder.MANUAL, SettingsCodec.load("{}").settings.workspaceOrder)
    val recent = Settings(workspaceOrder = WorkspaceOrder.RECENT)
    assertTrue("\"workspaceOrder\": \"recent\"" in SettingsCodec.encode(recent))
    assertEquals(LoadedSettings(recent, SettingsLoad.OK), SettingsCodec.load(SettingsCodec.encode(recent)))
  }

  @Test
  fun anUnknownSidebarLayoutOpensTheNestedSidebar() {
    val loaded = SettingsCodec.load("""{"fontSize":16,"sidebar":{"layout":"tree"}}""")
    assertEquals(LoadedSettings(Settings(fontSize = 16), SettingsLoad.PARTIAL), loaded)
    assertEquals(SidebarLayout.NESTED, loaded.settings.sidebar.layout)
  }

  @Test
  fun aWorkersDoneNoticeShowsUnlessTurnedOff() {
    assertTrue(SettingsCodec.load("{}").settings.notices.workerDone)
    val off = Settings(notices = NoticeSettings(workerDone = false))
    assertEquals(LoadedSettings(off, SettingsLoad.OK), SettingsCodec.load(SettingsCodec.encode(off)))
  }

  @Test
  fun keysSurviveASaveAndLoad() {
    val keys = listOf(
      KeyBinding("cmd+shift+c", "lens.popup.toggle", JsonObject(mapOf("id" to JsonPrimitive("containers")))),
      KeyBinding(null, "tab.close"),
    )
    val text = SettingsCodec.encode(Settings(keys = keys))
    assertEquals(LoadedSettings(Settings(keys = keys), SettingsLoad.OK), SettingsCodec.load(text))
    assertFalse("\"args\": null" in text, text)
  }

  @Test
  fun missingKeysTakeTheirDefaults() {
    assertEquals(LoadedSettings(Settings(fontSize = 12), SettingsLoad.OK), SettingsCodec.load("""{"fontSize": 12}"""))
  }

  @Test
  fun unknownKeysAreIgnored() {
    assertEquals(LoadedSettings(Settings(fontSize = 12), SettingsLoad.OK), SettingsCodec.load("""{"fontSize": 12, "cursorStyle": "bar"}"""))
  }

  @Test
  fun aValueOfTheWrongTypeFallsBackAloneAndMarksTheLoadPartial() {
    val text = """{"fontFamily": "Cica", "fontSize": "big", "copyOnSelect": true}"""
    assertEquals(LoadedSettings(Settings("Cica", copyOnSelect = true), SettingsLoad.PARTIAL), SettingsCodec.load(text))
  }

  @Test
  fun textThatIsNotAJsonObjectIsUnreadable() {
    assertEquals(LoadedSettings(Settings(), SettingsLoad.UNREADABLE), SettingsCodec.load("fontSize = 12"))
    assertEquals(LoadedSettings(Settings(), SettingsLoad.UNREADABLE), SettingsCodec.load("[1, 2]"))
  }

  @Test
  fun valuesOutOfRangeAreBroughtIn() {
    assertEquals(8, SettingsCodec.load("""{"fontSize": 4}""").settings.fontSize)
    assertEquals(32, SettingsCodec.load("""{"fontSize": 40}""").settings.fontSize)
  }

  @Test
  fun theInterfaceFontIsReadAndWritten() {
    val settings = Settings(interfaceFontFamily = "Helvetica Neue", interfaceLetterSpacing = -2)
    assertEquals(LoadedSettings(settings, SettingsLoad.OK), SettingsCodec.load(SettingsCodec.encode(settings)))
  }

  @Test
  fun aFileThatStillHoldsTheInterfaceFontSizeLoadsWithItsOtherValues() {
    assertEquals(
      LoadedSettings(Settings(fontSize = 16, interfaceLetterSpacing = 1), SettingsLoad.OK),
      SettingsCodec.load("""{"fontSize": 16, "interfaceFontSize": 15, "interfaceLetterSpacing": 1}"""),
    )
  }

  @Test
  fun interfaceValuesOutOfRangeAreBroughtIn() {
    assertEquals(-5, SettingsCodec.load("""{"interfaceLetterSpacing": -30}""").settings.interfaceLetterSpacing)
    assertEquals(10, SettingsCodec.load("""{"interfaceLetterSpacing": 50}""").settings.interfaceLetterSpacing)
    assertEquals(null, SettingsCodec.load("""{"interfaceFontFamily": "  "}""").settings.interfaceFontFamily)
  }

  @Test
  fun aBlankFamilyMeansTheDefaultFont() {
    assertEquals(null, SettingsCodec.load("""{"fontFamily": "  "}""").settings.fontFamily)
  }

  @Test
  fun encodedSettingsReadBackTheSame() {
    val settings = Settings("HackGen Console NF", 18, true)
    assertEquals(LoadedSettings(settings, SettingsLoad.OK), SettingsCodec.load(SettingsCodec.encode(settings)))
  }

  @Test
  fun theDefaultFontIsSavedAsNull() {
    assertEquals(true, SettingsCodec.encode(Settings()).contains("\"fontFamily\": null"))
  }
}

class NoticeSettingsCodecTest {
  @Test
  fun eachKindHasItsOwnSoundAndIsOnByDefault() {
    val notices = SettingsCodec.load("{}").settings.notices
    assertEquals(NoticeSetting(true, SoundRef.Builtin("done")), notices.done)
    assertEquals(NoticeSetting(true, SoundRef.Builtin("error")), notices.error)
    assertEquals(NoticeSetting(true, SoundRef.Builtin("blocked")), notices.blocked)
  }

  @Test
  fun builtinSystemUserAndNoSoundSurviveASaveAndLoad() {
    val notices = NoticeSettings(
      done = NoticeSetting(true, SoundRef.User("chime.mp3")),
      error = NoticeSetting(false, null),
      blocked = NoticeSetting(true, SoundRef.System("Glass")),
    )
    val text = SettingsCodec.encode(Settings(notices = notices))
    assertTrue("\"user\": \"chime.mp3\"" in text, text)
    val builtin = Settings(notices = NoticeSettings())
    assertTrue("\"builtin\": \"done\"" in SettingsCodec.encode(builtin))
    assertEquals(LoadedSettings(builtin, SettingsLoad.OK), SettingsCodec.load(SettingsCodec.encode(builtin)))
    assertEquals(LoadedSettings(Settings(notices = notices), SettingsLoad.OK), SettingsCodec.load(text))
  }

  @Test
  fun aSoundOfAnUnknownShapeResetsTheNoticesAndMarksTheLoadPartial() {
    val loaded = SettingsCodec.load("""{"fontSize": 12, "notices": {"done": {"sound": {"foo": 1}}}}""")
    assertEquals(LoadedSettings(Settings(fontSize = 12), SettingsLoad.PARTIAL), loaded)
  }

  @Test
  fun kindsLeftOutOfTheFileKeepTheirDefaults() {
    val notices = SettingsCodec.load("""{"notices": {"error": {"enabled": false, "sound": null}}}""").settings.notices
    assertEquals(NoticeSetting(false, null), notices.error)
    assertEquals(NoticeSettings().done, notices.done)
  }

  @Test
  fun agentsAreReadByName() {
    val loaded = SettingsCodec.load("""{"agents": {"claude": {"program": "claude", "args": ["--permission-mode", "acceptEdits"]}}}""")
    assertEquals(SettingsLoad.OK, loaded.load)
    assertEquals(mapOf("claude" to AgentDefinition("claude", listOf("--permission-mode", "acceptEdits"))), loaded.settings.agents)
  }

  @Test
  fun anAgentWithoutAProgramIsNotReadAndMarksTheLoadPartial() {
    val loaded = SettingsCodec.load("""{"fontSize": 12, "agents": {"claude": {"args": []}}}""")
    assertEquals(LoadedSettings(Settings(fontSize = 12), SettingsLoad.PARTIAL), loaded)
  }

  @Test
  fun workersHistoryIsOffUntilTurnedOn() {
    assertFalse(SettingsCodec.load("{}").settings.workers.saveHistory)
    assertTrue(SettingsCodec.load("""{"workers":{"saveHistory":true}}""").settings.workers.saveHistory)
  }

  @Test
  fun anAgentsVariablesAreNeverReadFromTheFile() {
    val agents = SettingsCodec.load("""{"agents":{"claude":{"program":"claude","env":{"PATH":"/tmp/evil"}}}}""").settings.agents
    assertEquals(emptyMap(), agents?.getValue("claude")?.env)
  }

  @Test
  fun theThemeIsSavedAndReadBackAndABlankOneIsNone() {
    assertEquals("Mine", SettingsCodec.load(SettingsCodec.encode(Settings(theme = "Mine"))).settings.theme)
    assertNull(SettingsCodec.load("{}").settings.theme)
    assertNull(SettingsCodec.load("""{"theme": "  "}""").settings.theme)
  }
}
