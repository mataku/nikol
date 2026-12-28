package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.settings.core.input.UserAction
import io.github.mataku.nikol.lens.runtime.LensCopy
import io.github.mataku.nikol.app.control.RoleEditor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.Density
import io.github.mataku.nikol.ui.core.interfaceFontFamily
import java.io.File
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.settings.core.input.KeyAction
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.settings.core.input.PopupLens
import io.github.mataku.nikol.app.input.keyMap
import io.github.mataku.nikol.settings.core.notice.NoticeKind
import io.github.mataku.nikol.settings.core.delegation.AgentDefinition
import io.github.mataku.nikol.app.delegation.Role
import io.github.mataku.nikol.app.delegation.RoleFields
import io.github.mataku.nikol.app.control.RoleEntry
import io.github.mataku.nikol.app.control.RunFolders
import io.github.mataku.nikol.settings.core.KeyBinding
import io.github.mataku.nikol.settings.core.NoticeSetting
import io.github.mataku.nikol.settings.core.NoticeSettings
import io.github.mataku.nikol.settings.core.sound.SoundChoices
import io.github.mataku.nikol.settings.core.sound.SoundRef
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SidebarLayout
import io.github.mataku.nikol.settings.core.WorkspaceOrder
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.SettingsPage
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.settings.core.terminal.ThemeProblem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SettingsScreenTest {
  private val commands = ArrayList<Command>()
  private var revealed = 0
  private val families = listOf("Cica", "Courier New", "Menlo")

  private fun screen(
    settings: Settings = Settings(),
    load: SettingsLoad = SettingsLoad.OK,
    usedFamily: String = "Menlo",
    families: List<String>? = this.families,
    pane: SettingsPage = SettingsPage.GENERAL,
  ): @Composable () -> Unit = {
    SettingsScreen(settings, load, families, usedFamily, "~/Library/Application Support/nikol/settings.json", Theme.DEFAULT, { commands += it }, { revealed++ }, initialPane = pane)
  }

  @Test
  fun theAgentsSectionSaysWhatOrchestrateAndWorkersRun() = runComposeUiTest {
    setContent {
      SettingsScreen(
        Settings(), SettingsLoad.OK, families, "Menlo", "~/s.json", Theme.DEFAULT, { commands += it }, { revealed++ },
        orchestration = OrchestrationInputs(ShownFolder("~/.config/nikol/roles") { revealed++ }, "~/o", ReviewRoles),
        initialPane = SettingsPage.ORCHESTRATION,
      )
    }
    onNodeWithText("Claude Code: claude --model <model> --effort <effort> --append-system-prompt-file ~/o/prompt.md").performScrollTo().assertExists()
    onNodeWithText("Before the task: the role's instructions, when the agent names a role").assertExists()
    onNodeWithText("claude: CLAUDE_CODE_SKIP_PROMPT_HISTORY=1 claude --permission-mode auto --settings <settings that allow writing its report> --model <model> --effort <effort>").assertExists()
    onNodeWithTag("reveal-roles").performScrollTo().performClick()
    assertEquals(1, revealed)
  }

  @Test
  fun theSwitchTurnsOffAWorkersDoneNotice() = runComposeUiTest {
    setContent(screen(Settings(), pane = SettingsPage.ORCHESTRATION))
    onNodeWithText("Show a notice in the window; no sound plays, since the agent you talk to reports the result").performScrollTo().assertExists()
    onNodeWithTag("notice-worker-done").performScrollTo().performClick()
    assertEquals(listOf<Command>(Command.SetWorkerDoneNotice(false)), commands)
  }

  @Test
  fun choosingWorkspacesAndAgentsApartSetsTheSidebarLayout() = runComposeUiTest {
    setContent(screen(Settings(), pane = SettingsPage.APPEARANCE))
    onNodeWithTag("sidebar-layout").performScrollTo().assertTextEquals("Agents under workspaces").performClick()
    onNodeWithTag("sidebar-layout-item-Workspaces and agents apart").performClick()
    assertEquals(listOf<Command>(Command.SetSidebarLayout(SidebarLayout.SPLIT)), commands)
  }

  @Test
  fun choosingLastUpdatedFirstSetsTheWorkspaceOrder() = runComposeUiTest {
    setContent(screen(Settings(), pane = SettingsPage.APPEARANCE))
    onNodeWithTag("workspace-order").performScrollTo().assertTextEquals("Manual").performClick()
    onNodeWithTag("workspace-order-item-Last updated first").performClick()
    assertEquals(listOf<Command>(Command.SetWorkspaceOrder(WorkspaceOrder.RECENT)), commands)
  }

  // Said whether or not a sidebar lens runs, so that the user knows before writing one that its manifest wins.
  @Test
  fun theSidebarLayoutSaysASidebarLensManifestOverridesIt() = runComposeUiTest {
    setContent(screen(Settings(), pane = SettingsPage.APPEARANCE))
    onNodeWithText(SIDEBAR_LAYOUT_NOTE).performScrollTo().assertExists()
  }

  @Test
  fun aSidebarLensThatSetsItsLayoutTakesTheChoiceAndIsNamed() = runComposeUiTest {
    setContent {
      SettingsScreen(
        Settings(), SettingsLoad.OK, families, "Menlo", "", Theme.DEFAULT, { commands += it }, {},
        appearance = AppearanceInputs(sidebarOverride = SidebarOverride(SidebarLayout.NESTED, "Timeline Sidebar")), initialPane = SettingsPage.APPEARANCE,
      )
    }
    onNodeWithText("$SIDEBAR_LAYOUT_NOTE Set by Timeline Sidebar.").performScrollTo().assertExists()
    onNodeWithTag("sidebar-layout").assertTextEquals("Agents under workspaces").performClick()
    onAllNodesWithTag("sidebar-layout-item-Workspaces and agents apart").assertCountEquals(0)
    assertEquals(emptyList(), commands)
  }

  @Test
  fun choosingHowManyIdleWorkersToKeepSetsTheLimit() = runComposeUiTest {
    setContent(screen(Settings(), pane = SettingsPage.ORCHESTRATION))
    onNodeWithText(IDLE_WORKERS_NOTE).performScrollTo().assertExists()
    onNodeWithTag("idle-worker-limit").performScrollTo().assertTextEquals("5").performClick()
    onNodeWithTag("idle-worker-limit-item-No limit").performClick()
    assertEquals(listOf<Command>(Command.SetIdleWorkerLimit(null)), commands)
  }

  @Test
  fun theHistorySwitchSaysWhatEachAgentKeepsAndTurnsItOn() = runComposeUiTest {
    setContent(screen(Settings(), pane = SettingsPage.ORCHESTRATION))
    onNodeWithText(WORKER_HISTORY_NOTE).performScrollTo().assertExists()
    onNodeWithText(SHELL_HISTORY_NOTE).performScrollTo().assertExists()
    onNodeWithTag("worker-history").performScrollTo().performClick()
    assertEquals(listOf<Command>(Command.SetSaveWorkerHistory(true)), commands)
  }

  @Test
  fun choosingAWorkerPermissionSetsItAndTheWorkersLineFollows() = runComposeUiTest {
    setContent(screen(Settings(workerPermissions = mapOf("claude" to "manual")), pane = SettingsPage.ORCHESTRATION))
    onNodeWithText("claude: CLAUDE_CODE_SKIP_PROMPT_HISTORY=1 claude --permission-mode manual --settings <settings that allow writing its report> --model <model> --effort <effort>").performScrollTo().assertExists()
    onNodeWithTag("permission-claude").performScrollTo().assertTextEquals("Ask every time").performClick()
    onNodeWithTag("permission-claude-item-Bypass permissions").performClick()
    assertEquals(listOf<Command>(Command.SetWorkerPermission("claude", "bypass")), commands)
  }

  @Test
  fun anAgentTheUserReplacedHasNoPicker() = runComposeUiTest {
    setContent(screen(Settings(agents = mapOf("codex" to AgentDefinition("codex", listOf("--verbose")))), pane = SettingsPage.ORCHESTRATION))
    onNodeWithText("Your agents setting replaces codex, so its own arguments decide; Nikol adds no permission flags").performScrollTo().assertExists()
    onAllNodesWithTag("permission-codex").assertCountEquals(0)
  }

  @Test
  fun theRunFoldersShowWhatTheyUseAndCanBeCleaned() = runComposeUiTest {
    var cleaned = 0
    setContent {
      SettingsScreen(
        Settings(), SettingsLoad.OK, families, "Menlo", "~/s.json", Theme.DEFAULT, { commands += it }, { revealed++ },
        orchestration = OrchestrationInputs(runs = RunsInputs("~/runs", RunFolders.Usage(3, 2 * 1024 * 1024, cleanable = true)) { cleaned++ }),
        initialPane = SettingsPage.ORCHESTRATION,
      )
    }
    onNodeWithText("Run folders: 3 folders, 2.0 MB in ~/runs; folders older than 7 days go when Nikol starts").performScrollTo().assertExists()
    onNodeWithTag("clean-runs").performClick()
    assertEquals(1, cleaned)
  }

  @Test
  fun aNikolThatDoesNotAnswerNikolAgentOffersNoCleaning() = runComposeUiTest {
    setContent {
      SettingsScreen(
        Settings(), SettingsLoad.OK, families, "Menlo", "~/s.json", Theme.DEFAULT, { commands += it }, { revealed++ },
        orchestration = OrchestrationInputs(runs = RunsInputs("~/runs", RunFolders.Usage(1, 10, cleanable = false))),
        initialPane = SettingsPage.ORCHESTRATION,
      )
    }
    onNodeWithTag("run-usage").performScrollTo().assertExists()
    onAllNodesWithTag("clean-runs").assertCountEquals(0)
  }

  @Test
  fun openingTheSettingsAgainOnAPageShowsItAfterTheUserMovedAway() = runComposeUiTest {
    var request by mutableStateOf(0)
    setContent {
      SettingsScreen(Settings(), SettingsLoad.OK, families, "Menlo", "~/s.json", Theme.DEFAULT, {}, {}, initialPane = SettingsPage.ORCHESTRATION, openRequest = request)
    }
    onNodeWithTag("settings-pane-general").performClick()
    onNodeWithTag("font-picker").assertExists()
    request++
    onNodeWithTag("permission-claude").performScrollTo().assertExists()
  }

  @Test
  fun theHelpExplainsOrchestrationAndLearnMoreAsksToOpenTheDocs() = runComposeUiTest {
    val opened = ArrayList<String>()
    setContent {
      SettingsScreen(Settings(), SettingsLoad.OK, families, "Menlo", "~/s.json", Theme.DEFAULT, {}, {}, initialPane = SettingsPage.ORCHESTRATION, onOpenLink = { opened += it })
    }
    onAllNodesWithTag("settings-help-more").assertCountEquals(0)
    onNodeWithTag("settings-help").performClick()
    onNodeWithTag("settings-help-more").performClick()
    assertEquals(listOf(ORCHESTRATION_DOCS_URL), opened)
    onAllNodesWithTag("settings-help-more").assertCountEquals(0)
  }

  @Test
  fun theSetupShowsTheLinkCommandItIsGivenAndNoneWithoutOne() = runComposeUiTest {
    var command by mutableStateOf<String?>("ln -sfn '/apps/nikol.app/nikol' ~/.local/bin/nikol")
    setContent {
      SettingsScreen(Settings(), SettingsLoad.OK, families, "Menlo", "~/s.json", Theme.DEFAULT, {}, {}, initialPane = SettingsPage.ORCHESTRATION, orchestration = OrchestrationInputs(linkCommand = command))
    }
    onNodeWithText("ln -sfn '/apps/nikol.app/nikol' ~/.local/bin/nikol").assertExists()
    onNodeWithText("~/.local/bin must be on your PATH. Nikol does not change your shell's settings, so add it there if it is not.").assertExists()
    command = null
    onAllNodesWithTag("copy-link-command").assertCountEquals(0)
    onNodeWithText("Open Nikol from its app in Applications to see the command for it.").assertExists()
  }

  @Test
  fun eachSidebarRowShowsItsOwnPage() = runComposeUiTest {
    setContent(screen())
    val controls = mapOf(
      SettingsPage.GENERAL to "font-picker",
      SettingsPage.APPEARANCE to "theme-picker",
      SettingsPage.NOTIFICATIONS to "notice-DONE",
      SettingsPage.KEYBOARD to "shortcut-New tab",
      SettingsPage.ORCHESTRATION to "permission-claude",
    )
    assertEquals(SettingsPage.entries.toSet(), controls.keys)
    for ((page, control) in controls) {
      onNodeWithTag("settings-pane-${page.name.lowercase()}").performClick()
      for ((other, otherControl) in controls) {
        if (other == page) onNodeWithTag(otherControl).performScrollTo().assertExists() else onAllNodesWithTag(otherControl).assertCountEquals(0)
      }
    }
  }

  @Test
  fun everyPageHasAnIconThatCanBeDrawn() {
    for (page in SettingsPage.entries) {
      val icon = settingsPageIcon(page, Density(2f))
      assertNotNull(icon, page.name)
      assertTrue(icon.intrinsicSize.width > 0f, page.name)
    }
  }

  @Test
  fun everyPageShowsTheWarningOfASettingsFileThatCouldNotBeRead() = runComposeUiTest {
    setContent(screen(load = SettingsLoad.UNREADABLE))
    onNodeWithText("settings.json could not be read, so the defaults are in use and changes are not saved.").assertExists()
    for (page in SettingsPage.entries) {
      onNodeWithTag("settings-pane-${page.name.lowercase()}").performClick()
      onNodeWithText("settings.json could not be read", substring = true).assertExists()
    }
  }

  @Test
  fun theOrchestrationPaneShowsWhatTheUserDecidesBeforeWhatNikolRuns() = runComposeUiTest {
    setContent(screen(pane = SettingsPage.ORCHESTRATION))
    val order = listOf("Setup", "Worker permissions", "Run folders", "What Nikol runs").map { heading ->
      onNodeWithText(heading).fetchSemanticsNode().positionInRoot.y
    }
    assertEquals(order.sorted(), order)
  }

  @Test
  fun thePopupButtonShowsTheChosenFamily() = runComposeUiTest {
    setContent(screen(Settings(fontFamily = "Cica"), usedFamily = "Cica"))
    onNodeWithTag("font-picker").assertTextEquals("Cica")
  }

  @Test
  fun choosingAFamilyFromThePopupSetsIt() = runComposeUiTest {
    setContent(screen())
    onNodeWithTag("font-picker").performClick()
    onNodeWithTag("font-item-Cica").performClick()
    assertEquals(listOf<Command>(Command.SetFontFamily("Cica")), commands)
    onAllNodesWithTag("font-item-Cica").assertCountEquals(0)
  }

  @Test
  fun theDefaultEntryGoesBackToTheDefaultFont() = runComposeUiTest {
    setContent(screen(Settings(fontFamily = "Cica"), usedFamily = "Cica"))
    onNodeWithTag("font-picker").performClick()
    onNodeWithTag("font-item-default").performClick()
    assertEquals(listOf<Command>(Command.SetFontFamily(null)), commands)
  }

  @Test
  fun typingNarrowsThePopupList() = runComposeUiTest {
    setContent(screen())
    onNodeWithTag("font-picker").performClick()
    onNodeWithTag("font-filter").performTextInput("cour")
    onAllNodesWithTag("font-item-Cica").assertCountEquals(0)
    onAllNodesWithTag("font-item-Courier New").assertCountEquals(1)
  }

  @Test
  fun theSliderSetsTheFontSize() = runComposeUiTest {
    setContent(screen(Settings(fontSize = 14)))
    onNodeWithTag("font-size-slider").performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(20f)) }
    assertEquals(listOf<Command>(Command.SetFontSize(20)), commands)
  }

  @Test
  fun theAppearancePaneHasNoInterfaceFontSize() = runComposeUiTest {
    setContent(screen(Settings(), pane = SettingsPage.APPEARANCE))
    onNodeWithTag("interface-font-size-slider").assertDoesNotExist()
  }

  @Test
  fun theLetterSpacingSliderSetsTheInterfaceLetterSpacing() = runComposeUiTest {
    setContent(screen(Settings(interfaceLetterSpacing = 0), pane = SettingsPage.APPEARANCE))
    onNodeWithTag("interface-letter-spacing-value").assertTextEquals("0%")
    onNodeWithTag("interface-letter-spacing-slider").performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(-3f)) }
    assertEquals(listOf<Command>(Command.SetInterfaceLetterSpacing(-3)), commands)
  }

  @Test
  fun aMissingInterfaceFamilyIsReported() = runComposeUiTest {
    setContent {
      SettingsScreen(Settings(interfaceFontFamily = "Gone Sans"), SettingsLoad.OK, families, "Menlo", "", Theme.DEFAULT, { commands += it }, {}, appearance = AppearanceInputs(usedInterfaceFamily = null), initialPane = SettingsPage.APPEARANCE)
    }
    onNodeWithText("Gone Sans is not installed; using Figtree.").assertExists()
    onNodeWithTag("interface-font-picker").assertTextEquals("Gone Sans")
  }

  @Test
  fun theDefaultInterfaceFontIsShownAsFigtree() = runComposeUiTest {
    setContent {
      SettingsScreen(Settings(), SettingsLoad.OK, families, "Menlo", "", Theme.DEFAULT, { commands += it }, {}, appearance = AppearanceInputs(interfaceFamilies = listOf("System", "Helvetica")), initialPane = SettingsPage.APPEARANCE)
    }
    onNodeWithTag("interface-font-picker").assertTextEquals("Default (Figtree)")
  }

  @Test
  fun choosingSystemIsNotReportedAsMissing() = runComposeUiTest {
    setContent {
      SettingsScreen(Settings(interfaceFontFamily = "System"), SettingsLoad.OK, families, "Menlo", "", Theme.DEFAULT, { commands += it }, {}, appearance = AppearanceInputs(usedInterfaceFamily = "System"), initialPane = SettingsPage.APPEARANCE)
    }
    onNodeWithText("Font used in the sidebar, tabs, lens panels and notices").assertExists()
  }

  private fun keyScreen(keys: KeyMap): @Composable () -> Unit = {
    SettingsScreen(Settings(), SettingsLoad.OK, families, "Menlo", "settings.json", Theme.DEFAULT, { commands += it }, { revealed++ }, keys = keys, initialPane = SettingsPage.KEYBOARD)
  }

  @Test
  fun everyShortcutAndPopupLensIsListedWithItsKey() = runComposeUiTest {
    setContent(keyScreen(keyMap(emptyList(), listOf(PopupLens("containers", "Containers")))))
    onNodeWithTag("shortcut-New tab").assertTextEquals("⌘T")
    onNodeWithTag("shortcut-Go to workspace 1 – 9").assertTextEquals("⌘1 – ⌘9")
    onNodeWithTag("shortcut-Open Containers").assertTextEquals("None")
  }

  @Test
  fun theKeyboardPageNamesTheActionsFolderListsEachActionAndShowsTheFolder() = runComposeUiTest {
    var shown = 0
    val keys = keyMap(emptyList(), actions = listOf(UserAction("new-branch", "New branch")))
    setContent {
      SettingsScreen(
        Settings(), SettingsLoad.OK, families, "Menlo", "settings.json", Theme.DEFAULT, { commands += it }, {}, keys = keys, initialPane = SettingsPage.KEYBOARD,
        actionsFolder = ShownFolder("~/.config/nikol/actions") { shown++ },
      )
    }
    onNodeWithTag("actions-note").assertTextContains("~/.config/nikol/actions", substring = true)
    onNodeWithTag("actions-note").assertTextContains("may run any program", substring = true)
    onNodeWithTag("reveal-actions").performClick()
    assertEquals(1, shown)
    onNodeWithTag("shortcut-Run New branch").performScrollTo().performClick()
    onNodeWithTag("shortcut-Run New branch").performKeyInput { withKeyDown(Key.MetaLeft) { withKeyDown(Key.ShiftLeft) { pressKey(Key.B) } } }
    assertEquals(listOf<Command>(Command.SetKey(KeyAction.Action("new-branch"), KeyChord("b", cmd = true, shift = true))), commands)
  }

  @Test
  fun aRecordedKeyIsSetAndAKeyInUseIsRefused() = runComposeUiTest {
    setContent(keyScreen(keyMap(emptyList(), listOf(PopupLens("containers", "Containers")))))
    onNodeWithTag("shortcut-Open Containers").performScrollTo().performClick()
    onNodeWithTag("shortcut-Open Containers").performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.T) } }
    onNodeWithText("⌘T is used by New tab").assertExists()
    onNodeWithTag("shortcut-Open Containers").performKeyInput { withKeyDown(Key.MetaLeft) { withKeyDown(Key.ShiftLeft) { pressKey(Key.C) } } }
    assertEquals(listOf<Command>(Command.SetKey(KeyAction.Popup("containers"), KeyChord("c", cmd = true, shift = true))), commands)
  }

  @Test
  fun aChangedShortcutGoesBackToItsDefault() = runComposeUiTest {
    setContent(keyScreen(keyMap(listOf(KeyBinding("cmd+shift+t", "tab.create")))))
    onNodeWithTag("shortcut-New tab").assertTextEquals("⇧⌘T")
    onNodeWithTag("shortcut-reset-New tab").performScrollTo().performClick()
    assertEquals(listOf<Command>(Command.ResetKey(KeyAction.Builtin("tab.create"))), commands)
  }

  @Test
  fun quitCannotBeRecorded() = runComposeUiTest {
    setContent(keyScreen(KeyMap.DEFAULT))
    onNodeWithTag("shortcut-Quit").performClick()
    onNodeWithTag("shortcut-Quit").assertTextEquals("⌘Q")
    onAllNodesWithText("Type the new key; Esc cancels, Delete removes it").assertCountEquals(0)
  }

  @Test
  fun theArrowKeysStepTheFontSizeByOne() = runComposeUiTest {
    setContent(screen(Settings(fontSize = 14)))
    onNodeWithTag("font-size-slider").requestFocus().performKeyInput { pressKey(Key.DirectionRight) }
    onNodeWithTag("font-size-slider").performKeyInput { pressKey(Key.DirectionLeft) }
    assertEquals(listOf<Command>(Command.SetFontSize(15), Command.SetFontSize(13)), commands)
  }

  @Test
  fun theSizeIsShownBesideTheSlider() = runComposeUiTest {
    setContent(screen(Settings(fontSize = 18)))
    onNodeWithTag("font-size-value").assertTextEquals("18")
  }

  @Test
  fun theSwitchTurnsOffWaitingAgentsOnTheDock() = runComposeUiTest {
    setContent {
      SettingsScreen(Settings(), SettingsLoad.OK, families, "Menlo", "", Theme.DEFAULT, { commands += it }, {}, initialPane = SettingsPage.NOTIFICATIONS)
    }
    onNodeWithTag("dock-badge-waiting").performScrollTo().performClick()
    assertEquals(listOf<Command>(Command.SetDockBadgeWaitingAgents(false)), commands)
  }

  @Test
  fun theSwitchTurnsOffTheLensesCountsOnTheDock() = runComposeUiTest {
    setContent {
      SettingsScreen(Settings(), SettingsLoad.OK, families, "Menlo", "", Theme.DEFAULT, { commands += it }, {}, initialPane = SettingsPage.NOTIFICATIONS)
    }
    onNodeWithTag("dock-badge-lenses").performScrollTo().performClick()
    assertEquals(listOf<Command>(Command.SetDockBadgeLenses(false)), commands)
  }

  @Test
  fun theSwitchTogglesCopyOnSelect() = runComposeUiTest {
    var settings by mutableStateOf(Settings())
    setContent {
      SettingsScreen(settings, SettingsLoad.OK, families, "Menlo", "", Theme.DEFAULT, { commands += it }, {})
    }
    onNodeWithTag("copy-on-select").performClick()
    settings = settings.copy(copyOnSelect = true)
    waitForIdle()
    onNodeWithTag("copy-on-select").performClick()
    assertEquals(listOf<Command>(Command.SetCopyOnSelect(true), Command.SetCopyOnSelect(false)), commands)
  }

  @Test
  fun theSwitchTogglesRestoringWorkspaces() = runComposeUiTest {
    var settings by mutableStateOf(Settings())
    setContent {
      SettingsScreen(settings, SettingsLoad.OK, families, "Menlo", "", Theme.DEFAULT, { commands += it }, {})
    }
    onNodeWithTag("restore-workspaces").performClick()
    settings = settings.copy(restoreWorkspaces = false)
    waitForIdle()
    onNodeWithTag("restore-workspaces").performClick()
    assertEquals(listOf<Command>(Command.SetRestoreWorkspaces(false), Command.SetRestoreWorkspaces(true)), commands)
  }

  @Test
  fun aMissingFamilyIsExplained() = runComposeUiTest {
    setContent(screen(Settings(fontFamily = "Cica"), usedFamily = "Menlo"))
    onNodeWithText("Cica is not installed; using Menlo.").assertExists()
  }

  @Test
  fun aReadableFileShowsNoWarning() = runComposeUiTest {
    setContent(screen())
    onAllNodesWithText("could not be read", substring = true).assertCountEquals(0)
    onAllNodesWithText("could not be used", substring = true).assertCountEquals(0)
  }

  @Test
  fun theFooterRevealsTheFile() = runComposeUiTest {
    setContent(screen())
    onNodeWithTag("reveal-settings").performScrollTo().performClick()
    assertEquals(1, revealed)
  }

  @Test
  fun thePopupWaitsForTheFamilies() = runComposeUiTest {
    setContent(screen(families = null))
    onNodeWithTag("font-picker").performClick()
    onNodeWithText("Loading fonts…").assertExists()
  }

  @Test
  fun drawsTheScreenForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    val settings = Settings(fontFamily = "Cica", fontSize = 14, copyOnSelect = true)
    for (page in SettingsPage.entries.filter { it != SettingsPage.ORCHESTRATION }) {
      val shot = ImageComposeScene(1640, 1040, Density(2f)) {
        SettingsScreen(
          settings, SettingsLoad.OK, listOf("Cica", "Courier New", "HackGen Console NF", "Menlo", "SF Mono"), "Menlo", "~/Library/Application Support/nikol/settings.json",
          Theme.DEFAULT, {}, {}, Modifier.fillMaxSize(), initialPane = page,
        )
      }
      try {
        File(directory, "settings-${page.name.lowercase()}.png").writeBytes(shot.render().encodeToData()!!.bytes)
      } finally {
        shot.close()
      }
    }
  }

  @Test
  fun drawsTheAgentsPaneForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    val shot = ImageComposeScene(1640, 2600, Density(2f)) {
      SettingsScreen(
        Settings(), SettingsLoad.OK, families, "Menlo", "~/s.json", Theme.DEFAULT, {}, {}, Modifier.fillMaxSize(),
        orchestration = OrchestrationInputs(
          ShownFolder("~/.config/nikol/roles"),
          "~/Library/Application Support/nikol/orchestrator",
          ReviewRoles,
          RunsInputs("~/Library/Application Support/nikol/runs", RunFolders.Usage(4, 120_000, cleanable = true)),
          "ln -sf '/Applications/nikol.app/Contents/app/resources/nikol' ~/.local/bin/nikol",
        ),
        initialPane = SettingsPage.ORCHESTRATION,
      )
    }
    try {
      File(directory, "settings-agents.png").writeBytes(shot.render().encodeToData()!!.bytes)
    } finally {
      shot.close()
    }
  }

  private fun themeScreen(settings: Settings = Settings(), problem: ThemeProblem? = null, theme: Theme = Theme.DEFAULT): @Composable () -> Unit = {
    SettingsScreen(
      settings,
      SettingsLoad.OK,
      families,
      "Menlo",
      "settings.json",
      theme,
      { commands += it },
      {},
      appearance = AppearanceInputs(themeFiles = listOf("Nord", "Solarized"), themeProblem = problem, themeFolder = ShownFolder("~/.config/nikol/themes")),
      initialPane = SettingsPage.APPEARANCE,
    )
  }

  @Test
  fun thePickerShowsTheThemeAndDefaultForNone() = runComposeUiTest {
    var settings by mutableStateOf(Settings())
    setContent { themeScreen(settings)() }
    onNodeWithTag("theme-picker").assertTextEquals("Default")
    settings = Settings(theme = "Nord")
    onNodeWithTag("theme-picker").assertTextEquals("Nord")
  }

  @Test
  fun choosingABuiltInOrFileThemeOrTheDefaultSetsIt() = runComposeUiTest {
    setContent(themeScreen(Settings(theme = "Dark")))
    onNodeWithTag("theme-picker").performClick()
    onNodeWithTag("theme-item-System").performClick()
    onNodeWithTag("theme-picker").performClick()
    onNodeWithTag("theme-item-Solarized").performClick()
    onNodeWithTag("theme-picker").performClick()
    onNodeWithTag("theme-item-default").performClick()
    assertEquals(listOf<Command>(Command.SetTheme("System"), Command.SetTheme("Solarized"), Command.SetTheme(null)), commands)
  }

  @Test
  fun aThemeThatCouldNotBeReadSaysSo() = runComposeUiTest {
    setContent(themeScreen(Settings(theme = "Gone"), ThemeProblem.Unreadable("Gone")))
    onNodeWithText("Gone could not be read, so the default theme is in use.").assertExists()
  }

  @Test
  fun skippedLinesOfAThemeAreListed() = runComposeUiTest {
    setContent(themeScreen(Settings(theme = "Nord"), ThemeProblem.BadLines("Nord", listOf(3, 7))))
    onNodeWithText("Lines 3, 7 of Nord could not be used and were skipped.").assertExists()
  }

  @Test
  fun drawsTheLightThemeForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    val shot = ImageComposeScene(1280, 900, Density(2f)) { themeScreen(Settings(theme = "Light"), theme = Theme.LIGHT)() }
    try {
      File(directory, "settings-light.png").writeBytes(shot.render().encodeToData()!!.bytes)
    } finally {
      shot.close()
    }
  }

  private val soundChoices = SoundChoices(listOf("Basso", "Glass", "Ping"), listOf("chime.mp3"), listOf("mp3", "wav"))

  private fun noticeScreen(settings: Settings = Settings(), sounds: SoundChoices? = soundChoices): @Composable () -> Unit = {
    SettingsScreen(settings, SettingsLoad.OK, families, "Menlo", "settings.json", Theme.DEFAULT, { commands += it }, { revealed++ }, notifications = NotificationInputs(sounds, ShownFolder("~/.config/nikol/sounds")), initialPane = SettingsPage.NOTIFICATIONS)
  }

  @Test
  fun eachNoticeShowsItsSound() = runComposeUiTest {
    setContent(noticeScreen())
    onNodeWithTag("sound-picker-DONE").performScrollTo().assertTextEquals("Nikol Done")
    onNodeWithTag("sound-picker-ERROR").assertTextEquals("Nikol Error")
    onNodeWithTag("sound-picker-BLOCKED").assertTextEquals("Nikol Waiting")
  }

  @Test
  fun theFinishNoticeSaysItIsSilentForTheTabOnScreen() = runComposeUiTest {
    setContent(noticeScreen())
    onNodeWithText("Show a notice in the window and play a sound, unless its tab is on screen and Nikol is focused").performScrollTo().assertExists()
    onAllNodesWithText("Show a notice in the window and play a sound").assertCountEquals(2)
  }

  @Test
  fun choosingASystemOrUserSoundOrNoneSetsIt() = runComposeUiTest {
    setContent(noticeScreen())
    onNodeWithTag("sound-picker-DONE").performScrollTo().performClick()
    onNodeWithTag("sound-item-DONE-system-Basso").performClick()
    onNodeWithTag("sound-picker-ERROR").performScrollTo().performClick()
    onNodeWithTag("sound-item-ERROR-user-chime.mp3").performClick()
    onNodeWithTag("sound-picker-BLOCKED").performScrollTo().performClick()
    onNodeWithTag("sound-item-BLOCKED-none").performClick()
    onNodeWithTag("sound-picker-DONE").performScrollTo().performClick()
    onNodeWithTag("sound-item-DONE-builtin-error").performClick()
    assertEquals(
      listOf<Command>(
        Command.SetNoticeSound(NoticeKind.DONE, SoundRef.System("Basso")),
        Command.SetNoticeSound(NoticeKind.ERROR, SoundRef.User("chime.mp3")),
        Command.SetNoticeSound(NoticeKind.BLOCKED, null),
        Command.SetNoticeSound(NoticeKind.DONE, SoundRef.Builtin("error")),
      ),
      commands,
    )
  }

  @Test
  fun theSwitchTurnsANoticeOff() = runComposeUiTest {
    setContent(noticeScreen())
    onNodeWithTag("notice-BLOCKED").performScrollTo().performClick()
    assertEquals(listOf<Command>(Command.SetNotice(NoticeKind.BLOCKED, false)), commands)
  }

  @Test
  fun theSoundOfANoticeThatIsOffCannotBeChosen() = runComposeUiTest {
    val off = Settings(notices = NoticeSettings().with(NoticeKind.DONE, NoticeSetting(false, SoundRef.System("Glass"))))
    setContent(noticeScreen(off))
    onNodeWithTag("sound-picker-DONE").performScrollTo().performClick()
    onAllNodesWithTag("sound-item-DONE-none").assertCountEquals(0)
  }

  @Test
  fun aSoundThatIsNotAvailableIsReported() = runComposeUiTest {
    val missing = Settings(notices = NoticeSettings().with(NoticeKind.DONE, NoticeSetting(true, SoundRef.System("Breeze"))))
    setContent(noticeScreen(missing))
    onNodeWithText("Breeze is not available; no sound plays.").performScrollTo().assertExists()
  }

  @Test
  fun nothingIsReportedMissingWhileTheSoundsAreStillLoading() = runComposeUiTest {
    val missing = Settings(notices = NoticeSettings().with(NoticeKind.DONE, NoticeSetting(true, SoundRef.System("Breeze"))))
    setContent(noticeScreen(missing, sounds = null))
    onAllNodesWithText("Breeze is not available; no sound plays.").assertCountEquals(0)
  }

  @Test
  fun theSoundFolderAndItsExtensionsAreShown() = runComposeUiTest {
    setContent(noticeScreen())
    onNodeWithText("Add your own sounds (mp3, wav) to ~/.config/nikol/sounds").performScrollTo().assertExists()
  }

  @Test
  fun theAgentIconFolderIsNamedAndRevealed() = runComposeUiTest {
    var icons = 0
    setContent {
      SettingsScreen(
        Settings(), SettingsLoad.OK, families, "Menlo", "settings.json", Theme.DEFAULT, { commands += it }, { revealed++ },
        appearance = AppearanceInputs(iconFolder = ShownFolder("~/.config/nikol/icons") { icons++ }), initialPane = SettingsPage.APPEARANCE,
      )
    }
    onNodeWithText("claude-code.svg", substring = true).performScrollTo().assertTextContains("~/.config/nikol/icons", substring = true)
    onNodeWithTag("reveal-icons").performScrollTo().performClick()
    assertEquals(1, icons)
  }

  @Test
  fun anOwnLensIsExportedUntilTheLensesFolderHoldsItAndThenRevealed() = runComposeUiTest {
    val exported = mutableListOf<String>()
    val revealedLenses = mutableListOf<String>()
    setContent {
      SettingsScreen(
        Settings(), SettingsLoad.OK, families, "Menlo", "settings.json", Theme.DEFAULT, { commands += it }, {},
        appearance = AppearanceInputs(ownLenses = OwnLenses("~/.config/nikol/lenses", mapOf("footer" to LensCopy.FOLDER, "header" to LensCopy.NOT_A_FOLDER), "it is already there", { exported += it }, { revealedLenses += it })),
        initialPane = SettingsPage.APPEARANCE,
      )
    }
    onNodeWithText("Export copies one to ~/.config/nikol/lenses", substring = true).performScrollTo().assertExists()
    onNodeWithTag("own-lens-problem").performScrollTo().assertTextEquals("Not exported: it is already there")
    onNodeWithTag("export-lens-sidebar").performScrollTo().performClick()
    onNodeWithTag("export-lens-header").assertDoesNotExist()
    onNodeWithTag("export-lens-footer").assertDoesNotExist()
    onNodeWithText("Your copy is in ~/.config/nikol/lenses/footer").performScrollTo().assertExists()
    onNodeWithText("~/.config/nikol/lenses/header is not a folder, so Nikol cannot export there").performScrollTo().assertExists()
    onNodeWithTag("reveal-lens-footer").performScrollTo().performClick()
    assertEquals(listOf("sidebar"), exported)
    assertEquals(listOf("footer"), revealedLenses)
  }

  @Test
  fun noExportIsOfferedUntilTheLensesFolderIsRead() = runComposeUiTest {
    setContent {
      SettingsScreen(Settings(), SettingsLoad.OK, families, "Menlo", "settings.json", Theme.DEFAULT, { commands += it }, {}, appearance = AppearanceInputs(), initialPane = SettingsPage.APPEARANCE)
    }
    onNodeWithTag("export-lens-sidebar").assertDoesNotExist()
    onNodeWithTag("reveal-lens-sidebar").assertDoesNotExist()
  }

  @Test
  fun theSoundButtonRevealsTheSoundFolder() = runComposeUiTest {
    var sounds = 0
    setContent {
      SettingsScreen(Settings(), SettingsLoad.OK, families, "Menlo", "settings.json", Theme.DEFAULT, { commands += it }, { revealed++ }, notifications = NotificationInputs(soundFolder = ShownFolder { sounds++ }), initialPane = SettingsPage.NOTIFICATIONS)
    }
    onNodeWithTag("reveal-sounds").performScrollTo().performClick()
    assertEquals(1, sounds)
    assertEquals(0, revealed)
  }

  private object ReviewRoles : RoleEditor {
    override fun entries() = listOf(
      RoleEntry("orchestrator", Role("orchestrator", null, null, null, null, "Hand work out."), null),
      RoleEntry("implement", Role("implement", "claude", "sonnet", null, "Writes and changes code, then runs the tests", "Make it."), null),
      RoleEntry("review", Role("review", "codex", null, "high", "Reviews a change and reports problems, without editing", "Review it."), null),
    )

    override fun save(name: String, change: (RoleFields) -> RoleFields): String? = null

    override fun create(name: String): String? = null

    override fun delete(name: String): String? = null

    override fun reveal(name: String): String? = null

    override fun showTemplates(): String? = null

    override fun templateFiles(set: String) = emptyList<io.github.mataku.nikol.app.control.TemplateFile>()

    override fun copySet(set: String) = io.github.mataku.nikol.app.control.SetCopy(emptyList(), emptyList(), null)
  }
}
