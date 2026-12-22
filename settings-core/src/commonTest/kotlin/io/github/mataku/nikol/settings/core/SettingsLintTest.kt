package io.github.mataku.nikol.settings.core

import io.github.mataku.nikol.settings.core.input.PopupLens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettingsLintTest {
  private class FakeFiles : SettingsLintFiles {
    val texts = HashMap<String, String>()
    val others = HashSet<String>()

    override fun size(path: String): Long? = texts[path]?.length?.toLong()

    override fun exists(path: String): Boolean = path in texts || path in others

    override fun read(path: String, maxBytes: Long): String? = texts[path]?.takeIf { it.length <= maxBytes }
  }

  private val files = FakeFiles()

  private fun lint(settings: String?, popups: List<PopupLens>? = null): List<SettingsProblem> {
    settings?.let { files.texts["/config/settings.json"] = it }
    return lintSettings("/config", files, popups)
  }

  private fun messages(settings: String, popups: List<PopupLens>? = null) = lint(settings, popups).map { it.message }

  @Test
  fun noSettingsFileIsNikolsDefaults() {
    assertEquals(emptyList(), lint(null))
  }

  @Test
  fun whatNikolWritesHasNoProblems() {
    assertEquals(emptyList(), lint(SettingsCodec.encode(Settings())))
    val changed = Settings(
      fontSize = 16,
      keys = listOf(KeyBinding("cmd+shift+t", "tab.create")),
      theme = "Dark",
      workerPermissions = mapOf("claude" to "manual"),
      dockBadge = DockBadgeSettings(waitingAgents = false, lenses = false),
      notices = NoticeSettings(workerDone = false),
      workers = WorkerSettings(saveHistory = true, idleLimit = null),
      sidebar = SidebarSettings(SidebarLayout.NESTED),
      workspaceOrder = WorkspaceOrder.RECENT,
    )
    assertEquals(emptyList(), lint(SettingsCodec.encode(changed)))
  }

  @Test
  fun reportsTextThatIsNotAJsonObject() {
    assertTrue(messages("{")[0].startsWith("not valid JSON"))
    assertEquals(listOf("not a JSON object"), messages("[]"))
  }

  @Test
  fun reportsUnknownKeysAtEveryLevel() {
    assertEquals(
      listOf("unknown key \"fontsize\"", "unknown key \"notices.done.enabld\"", "unknown key \"keys.0.cmd\"", "unknown key \"agents.mine.prog\""),
      messages("""{"fontsize":12,"notices":{"done":{"enabld":false}},"keys":[{"key":"cmd+t","cmd":"tab.create","command":"tab.create"}],"agents":{"mine":{"program":"x","prog":"y"}}}"""),
    )
  }

  @Test
  fun aKeyNikolCannotReadIsReportedAsLeftOut() {
    val problems = messages("""{"fontSize":"large","copyOnSelect":"yes"}""")
    assertEquals(2, problems.size, problems.toString())
    assertTrue(problems[0].startsWith("\"fontSize\" cannot be read, so Nikol leaves it out"), problems[0])
    assertTrue(problems[1].startsWith("\"copyOnSelect\" cannot be read"), problems[1])
  }

  @Test
  fun anUnknownSidebarLayoutIsReportedAsLeftOut() {
    val problems = messages("""{"sidebar":{"layout":"tree"}}""")
    assertEquals(1, problems.size, problems.toString())
    assertTrue(problems[0].startsWith("\"sidebar\" cannot be read, so Nikol leaves it out"), problems[0])
  }

  @Test
  fun reportsSizesNikolBringsIntoRange() {
    assertEquals(
      listOf(
        "\"fontSize\" must be from 8 to 32; Nikol uses 32",
        "\"interfaceLetterSpacing\" must be from -5 to 10; Nikol uses 10",
      ),
      messages("""{"fontSize":40,"interfaceLetterSpacing":12}"""),
    )
  }

  @Test
  fun aSettingNikolNoLongerHasIsReportedWithWhatReplacesIt() {
    assertEquals(
      listOf("\"interfaceFontSize\" is no longer a setting, so Nikol leaves it out; a header, footer or sidebar lens sets the size of its own text with fontSize"),
      messages("""{"interfaceFontSize":15}"""),
    )
  }

  @Test
  fun reportsShortcutsNikolCannotFollow() {
    assertEquals(
      listOf(
        "\"keys\": tab.dance cannot have a shortcut",
        "\"keys\": \"cmd+banana\" is not a key Nikol can read",
        "\"keys\": Quit cannot be changed",
        "\"keys\": ⌘Y is used by New workspace",
      ),
      messages(
        """{"keys":[{"key":"cmd+x","command":"tab.dance"},{"key":"cmd+banana","command":"tab.next"},{"key":"cmd+w","command":"app.quit"},
          {"key":"cmd+y","command":"workspace.create"},{"key":"cmd+y","command":"tab.next"}]}""",
      ),
    )
  }

  @Test
  fun reportsAShortcutToAPopupLensThatIsNotThere() {
    val settings = """{"keys":[{"key":"cmd+shift+e","command":"lens.popup.toggle","args":{"id":"containres"}},{"key":"cmd+shift+i","command":"lens.popup.toggle","args":{"id":"inbox"}}]}"""
    assertEquals(
      listOf("\"keys\": lens.popup.toggle names \"containres\", but no enabled popup lens is in a folder of that name"),
      messages(settings, listOf(PopupLens("inbox", "Inbox"), PopupLens("containers", "Containers"))),
    )
    assertEquals(emptyList(), messages(settings))
  }

  @Test
  fun reportsWorkerPermissionsNikolDoesNotKnow() {
    assertEquals(
      listOf("\"workerPermissions.claude\" must be one of auto, manual, bypass; Nikol uses manual", "\"workerPermissions.gemini\": Nikol has worker permissions only for claude and codex"),
      messages("""{"workerPermissions":{"claude":"ask","gemini":"auto"}}"""),
    )
  }

  @Test
  fun reportsAnAgentWithoutAProgram() {
    assertEquals(listOf("\"agents.mine.program\" is empty"), messages("""{"agents":{"mine":{"program":" "}}}"""))
  }

  @Test
  fun reportsAThemeFileThatIsMissingOrHasLinesNikolCannotRead() {
    assertEquals(listOf(SettingsProblem("themes/Nord", "cannot be read or is larger than 256 KiB, so Nikol uses the default theme")), lint("""{"theme":"Nord"}"""))
    files.texts["/config/themes/Nord"] = "background = #2e3440\nforeground = nope\npalette = 0=#3b4252\n"
    assertEquals(listOf(SettingsProblem("themes/Nord", "Nikol cannot read line 2")), lint("""{"theme":"Nord"}"""))
    assertEquals(listOf("\"theme\" must be Light, Dark, System, Neon or the name of a file in themes/"), messages("""{"theme":"../settings.json"}"""))
  }

  @Test
  fun reportsSoundsThatAreNotThere() {
    files.texts["/config/sounds/ding.aiff"] = "x"
    assertEquals(
      listOf(
        SettingsProblem("settings.json", "\"notices.done.sound\": Nikol has no built-in sound \"tada\""),
        SettingsProblem("sounds/gong.aiff", "does not exist, so the error notice plays no sound"),
      ),
      lint("""{"notices":{"done":{"sound":{"builtin":"tada"}},"error":{"sound":{"user":"gong.aiff"}},"blocked":{"sound":{"user":"ding.aiff"}}}}"""),
    )
  }

  @Test
  fun aSettingsPathThatIsNotARegularFileIsReported() {
    files.others += "/config/settings.json"
    assertEquals(listOf(SettingsProblem("settings.json", "not a regular file, so Nikol uses its defaults")), lint(null))
  }

  @Test
  fun aSettingsFileLargerThanTheLimitIsReported() {
    assertEquals(listOf(SettingsProblem("settings.json", "cannot be read or is larger than 256 KiB")), lint("{}" + " ".repeat(MAX_SETTINGS_BYTES.toInt())))
  }

  @Test
  fun aIdleWorkerLimitBelowOneIsReported() {
    assertEquals(
      listOf("\"workers.idleLimit\" must be 1 or more, or null for no limit; Nikol uses 1"),
      lint("""{"workers":{"idleLimit":0}}""").map { it.message },
    )
  }
}
