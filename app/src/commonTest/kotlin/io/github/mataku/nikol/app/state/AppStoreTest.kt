package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.agent.AgentMark
import io.github.mataku.nikol.app.git.PanePlace
import io.github.mataku.nikol.settings.core.input.KeyAction
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.settings.core.DockBadgeSettings
import io.github.mataku.nikol.settings.core.SidebarLayout
import io.github.mataku.nikol.settings.core.SidebarSettings
import io.github.mataku.nikol.settings.core.KeyBinding
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import io.github.mataku.nikol.app.persist.AgentApp
import io.github.mataku.nikol.app.delegation.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.app.delegation.Role
import io.github.mataku.nikol.app.persist.SavedLayout
import io.github.mataku.nikol.settings.core.LoadedSettings
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.PasteResult
import io.github.mataku.nikol.terminal.runtime.process.Foreground
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AppStoreTest {
  private val host = FakeHost()
  private val clipboard = FakeClipboard()
  private val posted = ArrayList<() -> Unit>()
  private var orchestrator: Role? = null
  private var reads = 0
  private val written = ArrayList<Map<String, String>>()
  private val orchestratorFiles = object : OrchestratorFiles {
    override val folder = "/support/orchestrator"

    override fun read() = orchestrator.also { reads++ }

    override fun write(files: Map<String, String>) = true.also { written += files }
  }
  private var wallTime = 0L
  private val store = AppStore(host, clipboard, orchestratorFiles = orchestratorFiles, wallClock = { wallTime }) { posted += it }
  private val state get() = store.state.value

  private fun send(id: TerminalId, event: TerminalEvent) {
    host.listeners.getValue(id)(event)
    posted.toList().also { posted.clear() }.forEach { it() }
  }

  private fun create(size: GridSize? = null): TerminalId {
    store.run(Command.CreateWorkspace(size))
    return state.active!!
  }

  private fun report(state: ProgramStatus.State) =
    TerminalEvent.StatusReported(ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""))

  private fun workspaceOf(terminal: TerminalId) = state.workspaces.single { workspace -> workspace.tabs.any { it.terminal == terminal } }.id

  private fun tabOf(terminal: TerminalId) = state.workspaces.flatMap { it.tabs }.single { it.terminal == terminal }.id

  private fun createTab(): TerminalId {
    store.run(Command.CreateTab())
    return state.active!!
  }

  @Test
  fun createStartsATerminalInANewActiveWorkspace() {
    val id = create(GridSize(100, 30))
    assertEquals(mapOf<TerminalId, GridSize?>(id to GridSize(100, 30)), host.created.toMap())
    assertEquals(listOf(id), state.workspaces.map { it.activeTerminal })
    assertEquals(state.workspaces.single().id, state.activeWorkspace)
    assertTrue(id in state.terminals)
  }

  @Test
  fun createWithoutAHintLetsTheHostChooseTheSize() {
    val id = create()
    assertNull(host.created.getValue(id))
  }

  @Test
  fun aNewTabForAnAgentTypesItsCommandIntoTheShell() {
    create()
    store.run(Command.CreateTab(NewTab.Agent(AgentApp.CLAUDE_CODE)))
    assertEquals("claude\r", host.inputs[state.active])
    store.run(Command.CreateTab(NewTab.Agent(AgentApp.CODEX)))
    assertEquals("codex\r", host.inputs[state.active])
    assertEquals(3, state.currentWorkspace!!.tabs.size)
  }

  @Test
  fun theOrchestratorTabStartsTheAgentItsRoleNamesWithTheGuide() {
    orchestrator = Role(ORCHESTRATOR_ROLE, "codex", null, null, null, "")
    create()
    store.run(Command.CreateTab(NewTab.Orchestrator))
    assertEquals("sh '/support/orchestrator/start.sh'\r", host.inputs[state.active])
    assertEquals(setOf("prompt.md", "instructions.toml", "start.sh"), written.single().keys)
  }

  @Test
  fun noTabOpensWhenTheOrchestratorsFilesCannotBeWritten() {
    val store = AppStore(host, clipboard, orchestratorFiles = object : OrchestratorFiles {
      override val folder = "/support/orchestrator"

      override fun read(): Role? = null

      override fun write(files: Map<String, String>) = false
    }) { posted += it }
    store.run(Command.CreateWorkspace())
    store.run(Command.CreateTab(NewTab.Orchestrator))
    assertEquals(1, store.state.value.currentWorkspace!!.tabs.size)
    assertTrue(store.state.value.overlays.showingNewTabMenu)
    assertEquals("Nikol could not write the orchestrator's files in /support/orchestrator", store.state.value.overlays.floating.let { it as? Floating.NewTabMenu }?.orchestratorSummary)
  }

  @Test
  fun anOrchestratorTheMenuCannotStartOpensNoTab() {
    orchestrator = Role(ORCHESTRATOR_ROLE, "gemini", null, null, null, "")
    create()
    store.run(Command.OpenNewTabMenu)
    store.run(Command.CreateTab(NewTab.Orchestrator))
    assertEquals(1, state.currentWorkspace!!.tabs.size)
    assertTrue(state.overlays.showingNewTabMenu)
    assertEquals(orchestratorSummary(orchestrator), state.overlays.floating.let { it as? Floating.NewTabMenu }?.orchestratorSummary)
  }

  @Test
  fun openingTheMenuReadsTheOrchestratorRoleOnce() {
    create()
    reads = 0
    store.run(Command.OpenNewTabMenu)
    assertEquals(1, reads)
  }

  @Test
  fun openingTheMenuReadsTheOrchestratorRole() {
    orchestrator = Role(ORCHESTRATOR_ROLE, "codex", null, null, null, "")
    create()
    store.run(Command.OpenNewTabMenu)
    assertEquals("Codex hands work to other agents in new tabs", state.overlays.floating.let { it as? Floating.NewTabMenu }?.orchestratorSummary)
  }

  @Test
  fun aNewShellTabTypesNothing() {
    create()
    val tab = createTab()
    assertNull(host.inputs[tab])
  }

  @Test
  fun theNewTabMenuClosesWhenATabIsOpened() {
    create()
    store.run(Command.OpenNewTabMenu)
    assertTrue(state.overlays.showingNewTabMenu)
    store.run(Command.CreateTab(NewTab.Agent(AgentApp.CODEX)))
    assertFalse(state.overlays.showingNewTabMenu)
  }

  @Test
  fun theNewTabMenuClosesWithoutOpeningATab() {
    create()
    store.run(Command.OpenNewTabMenu)
    store.run(Command.CloseNewTabMenu)
    assertFalse(state.overlays.showingNewTabMenu)
    assertEquals(1, state.currentWorkspace!!.tabs.size)
  }

  @Test
  fun newWorkspacesGoLastAndBecomeActive() {
    val first = create()
    val second = create()
    assertEquals(listOf(first, second), state.workspaces.map { it.activeTerminal })
    assertEquals(second, state.active)
  }

  @Test
  fun selectMakesAWorkspaceActiveWithoutClosingTheOthers() {
    val first = create()
    create()
    store.run(Command.SelectWorkspace(workspaceOf(first)))
    assertEquals(first, state.active)
    assertTrue(host.closed.isEmpty())
  }

  @Test
  fun selectingAnUnknownWorkspaceDoesNothing() {
    val id = create()
    store.run(Command.SelectWorkspace(WorkspaceId(99)))
    assertEquals(id, state.active)
  }

  @Test
  fun selectAtUsesTheSidebarOrderAndIgnoresPositionsOutsideIt() {
    val first = create()
    create()
    store.run(Command.SelectWorkspaceAt(0))
    assertEquals(first, state.active)
    store.run(Command.SelectWorkspaceAt(5))
    assertEquals(first, state.active)
  }

  @Test
  fun nextAndPreviousWrapAroundAtTheEnds() {
    val first = create()
    val second = create()
    val third = create()
    store.run(Command.NextWorkspace)
    assertEquals(first, state.active)
    store.run(Command.PreviousWorkspace)
    assertEquals(third, state.active)
    store.run(Command.PreviousWorkspace)
    assertEquals(second, state.active)
  }

  @Test
  fun closingAWorkspaceRemovesItAndClosesItsTerminal() {
    val first = create()
    val second = create()
    store.run(Command.CloseWorkspace(workspaceOf(second)))
    assertEquals(listOf(first), state.workspaces.map { it.activeTerminal })
    assertEquals(listOf(second), host.closed)
    assertFalse(state.quitting)
  }

  @Test
  fun closingTheActiveWorkspaceActivatesTheNextOneOrElseThePrevious() {
    val first = create()
    val second = create()
    val third = create()
    store.run(Command.SelectWorkspace(workspaceOf(second)))
    store.run(Command.CloseWorkspace(workspaceOf(second)))
    assertEquals(third, state.active)
    store.run(Command.CloseWorkspace(workspaceOf(third)))
    assertEquals(first, state.active)
  }

  @Test
  fun closingAHiddenWorkspaceKeepsTheActiveOne() {
    val first = create()
    val second = create()
    store.run(Command.CloseWorkspace(workspaceOf(first)))
    assertEquals(second, state.active)
  }

  @Test
  fun closingTheLastWorkspaceQuitsAtOnce() {
    val id = create()
    store.run(Command.CloseWorkspace(workspaceOf(id)))
    assertTrue(state.quitting)
    assertTrue(state.workspaces.isEmpty())
  }

  @Test
  fun anExitRemovesTheTerminalAndItsWorkspaceAndReleasesIt() {
    val first = create()
    val second = create()
    send(second, TerminalEvent.Exited(3))
    assertEquals(listOf(first), state.workspaces.map { it.activeTerminal })
    assertFalse(second in state.terminals)
    assertEquals(first, state.active)
    assertEquals(listOf(second), host.released)
    assertFalse(state.quitting)
  }

  @Test
  fun aClosedWorkspaceIsReleasedWhenItsTerminalExits() {
    create()
    val second = create()
    store.run(Command.CloseWorkspace(workspaceOf(second)))
    assertTrue(second in state.terminals)
    send(second, TerminalEvent.Exited(0))
    assertFalse(second in state.terminals)
    assertEquals(listOf(second), host.released)
  }

  @Test
  fun theLastExitQuits() {
    val id = create()
    send(id, TerminalEvent.Exited(0))
    assertTrue(state.quitting)
  }

  @Test
  fun aPendingPasteGoesToItsTerminalAfterASwitch() {
    val first = create()
    create()
    store.run(Command.SelectWorkspace(workspaceOf(first)))
    host.unsafe = true
    clipboard.text = "x\n"
    store.run(Command.Paste)
    store.run(Command.NextWorkspace)
    store.run(Command.ConfirmPaste)
    assertEquals(listOf(Triple(first, "x\n", true)), host.pasted)
  }

  @Test
  fun aPendingPasteIsDroppedWhenItsTerminalExits() {
    val first = create()
    create()
    store.run(Command.SelectWorkspace(workspaceOf(first)))
    host.unsafe = true
    clipboard.text = "x\n"
    store.run(Command.Paste)
    send(first, TerminalEvent.Exited(0))
    assertNull(state.overlays.pendingPaste)
  }

  @Test
  fun theShortcutListOpensClosesAndHides() {
    store.run(Command.ToggleShortcuts)
    assertTrue(state.overlays.showingShortcuts)
    store.run(Command.ToggleShortcuts)
    assertFalse(state.overlays.showingShortcuts)
    store.run(Command.ToggleShortcuts)
    store.run(Command.HideShortcuts)
    assertFalse(state.overlays.showingShortcuts)
  }

  @Test
  fun aShortcutKeyIsSavedWithTheSettings() {
    val saved = mutableListOf<Settings>()
    val store = AppStore(host, clipboard, saveSettings = { saved += it }) { posted += it }
    val chord = KeyChord("c", cmd = true, shift = true)
    store.run(Command.SetKey(KeyAction.Popup("containers"), chord))
    assertEquals(listOf(KeyBinding("cmd+shift+c", "lens.popup.toggle", JsonObject(mapOf("id" to JsonPrimitive("containers"))))), store.state.value.settings.keys)
    store.run(Command.ResetKey(KeyAction.Popup("containers")))
    assertEquals(emptyList(), store.state.value.settings.keys)
    assertEquals(2, saved.size)
  }

  @Test
  fun aPopupOpensClosesAndGivesWayToAnother() {
    create()
    store.run(Command.TogglePopup("containers"))
    assertEquals("containers", state.overlays.popupLens)
    store.run(Command.TogglePopup("launcher"))
    assertEquals("launcher", state.overlays.popupLens)
    store.run(Command.TogglePopup("launcher"))
    assertNull(state.overlays.popupLens)
    store.run(Command.TogglePopup("containers"))
    store.run(Command.ClosePopup)
    assertNull(state.overlays.popupLens)
  }

  @Test
  fun onlyOneOfTheShortcutListTheNewTabMenuAndAPopupShows() {
    create()
    store.run(Command.ToggleShortcuts)
    store.run(Command.TogglePopup("containers"))
    assertEquals(Floating.Popup("containers"), state.overlays.floating)
    store.run(Command.ToggleShortcuts)
    assertEquals(Floating.Shortcuts, state.overlays.floating)
    store.run(Command.OpenNewTabMenu)
    assertTrue(state.overlays.showingNewTabMenu)
    assertFalse(state.overlays.showingShortcuts)
  }

  @Test
  fun closingOneLeavesAnotherThatOpenedSince() {
    create()
    store.run(Command.TogglePopup("containers"))
    store.run(Command.HideShortcuts)
    store.run(Command.CloseNewTabMenu)
    assertEquals("containers", state.overlays.popupLens)
    store.run(Command.ToggleShortcuts)
    store.run(Command.ClosePopup)
    assertTrue(state.overlays.showingShortcuts)
  }

  @Test
  fun theShortcutListStaysWhenTheTabOnScreenChanges() {
    val first = create()
    createTab()
    store.run(Command.ToggleShortcuts)
    store.run(Command.SelectTab(tabOf(first)))
    assertTrue(state.overlays.showingShortcuts)
  }

  @Test
  fun writesTextToTheClipboard() {
    store.run(Command.WriteClipboard("https://example.com"))
    assertEquals("https://example.com", clipboard.text)
  }

  @Test
  fun aSideLensShowsGivesWayToAnotherAndHidesOnItsOwnButton() {
    create()
    store.run(Command.ToggleSide("inbox"))
    assertEquals("inbox", state.sideLens)
    store.run(Command.ToggleSide("simulators"))
    assertEquals("simulators", state.sideLens)
    createTab()
    assertEquals("simulators", state.sideLens)
    store.run(Command.ToggleSide("simulators"))
    assertNull(state.sideLens)
  }

  @Test
  fun showingASideLensLeavesItShown() {
    create()
    store.run(Command.ShowSide("markdown"))
    assertEquals("markdown", state.sideLens)
    store.run(Command.ShowSide("markdown"))
    assertEquals("markdown", state.sideLens)
  }

  @Test
  fun aSideLensHidesOnlyItsOwnSide() {
    create()
    store.run(Command.HideSide("markdown"))
    assertNull(state.sideLens)
    store.run(Command.ShowSide("inbox"))
    store.run(Command.HideSide("markdown"))
    assertEquals("inbox", state.sideLens)
    store.run(Command.HideSide("inbox"))
    assertNull(state.sideLens)
  }

  @Test
  fun aPopupClosesWhenTheTabOnScreenChanges() {
    val first = create()
    store.run(Command.TogglePopup("containers"))
    createTab()
    assertNull(state.overlays.popupLens)

    store.run(Command.TogglePopup("containers"))
    store.run(Command.SelectTab(tabOf(first)))
    assertNull(state.overlays.popupLens)

    val other = create()
    store.run(Command.TogglePopup("containers"))
    store.run(Command.SelectWorkspace(workspaceOf(first)))
    assertNull(state.overlays.popupLens)
    store.run(Command.SelectWorkspace(workspaceOf(other)))

    store.run(Command.TogglePopup("containers"))
    store.run(Command.CloseWorkspace(workspaceOf(other)))
    assertNull(state.overlays.popupLens)
  }

  @Test
  fun anActionsQuestionTakesTheFloatingPlaceAndClosesAsAPopupDoes() {
    create()
    store.run(Command.TogglePopup("containers"))
    store.run(Command.ShowActionQuestion(1))
    assertEquals(1, state.overlays.actionQuestion)
    assertNull(state.overlays.popupLens)

    // Answered: only its own question goes, not one that opened since.
    store.run(Command.ShowActionQuestion(2))
    store.run(Command.HideActionQuestion(1))
    assertEquals(2, state.overlays.actionQuestion)
    store.run(Command.HideActionQuestion(2))
    assertNull(state.overlays.floating)

    store.run(Command.ShowActionQuestion(3))
    store.run(Command.ClosePopup)
    assertNull(state.overlays.floating)

    store.run(Command.ShowActionQuestion(4))
    createTab()
    assertNull(state.overlays.floating)

    store.run(Command.ShowActionQuestion(5))
    store.run(Command.ToggleShortcuts)
    assertNull(state.overlays.actionQuestion)

    val before = state
    store.run(Command.RunAction("new-branch"))
    assertEquals(before, state)
  }

  @Test
  fun aPopupStaysWhileTheTabOnScreenStays() {
    val id = create()
    store.run(Command.TogglePopup("containers"))
    send(id, TerminalEvent.TitleChanged("vim"))
    store.run(Command.WindowFocus(false))
    store.run(Command.SelectTab(tabOf(id)))
    assertEquals("containers", state.overlays.popupLens)
  }

  @Test
  fun aTitleThatOnlyTurnsItsSpinnerLeavesTheStateAsItWas() {
    val id = create()
    send(id, TerminalEvent.TitleChanged("✳ Fix the build"))
    val before = state
    send(id, TerminalEvent.TitleChanged("⠂ Fix the build"))
    send(id, TerminalEvent.TitleChanged("⠐ Fix the build"))
    assertSame(before, state)
    send(id, TerminalEvent.TitleChanged("⠂ Add a scrollbar"))
    assertEquals("⠂ Add a scrollbar", state.terminals.getValue(id).title)
  }

  @Test
  fun eventsChangeStateOnlyThroughThePoster() {
    val id = create()
    host.listeners.getValue(id)(TerminalEvent.TitleChanged("vim"))
    assertEquals("", state.terminals.getValue(id).title)
    posted.single()()
    assertEquals("vim", state.terminals.getValue(id).title)
  }

  @Test
  fun aReportKeepsTheWallClockTimeItArrived() {
    val id = create()
    wallTime = 1_700_000_000_000
    send(id, report(ProgramStatus.State.DONE))
    assertEquals(1_700_000_000_000, state.terminals.getValue(id).agent.agents.single().stateSince)
  }

  @Test
  fun statusReportsAreKeptAsRecords() {
    val id = create()
    send(id, report(ProgramStatus.State.WORKING))
    assertEquals(AgentMark.WORKING, state.terminals.getValue(id).agent.agents.single().mark)
  }

  @Test
  fun aDoneInAHiddenWorkspaceStaysUnreadUntilItIsSelected() {
    val first = create()
    create()
    send(first, report(ProgramStatus.State.DONE))
    assertTrue(state.terminals.getValue(first).agent.hasUnread)
    store.run(Command.SelectWorkspace(workspaceOf(first)))
    assertFalse(state.terminals.getValue(first).agent.hasUnread)
  }

  @Test
  fun aDoneInTheWorkspaceOnScreenIsSeenAtOnce() {
    val id = create()
    send(id, report(ProgramStatus.State.DONE))
    assertFalse(state.terminals.getValue(id).agent.hasUnread)
  }

  @Test
  fun aDoneWhileTheWindowIsUnfocusedIsSeenWhenTheFocusReturns() {
    val id = create()
    store.run(Command.WindowFocus(false))
    send(id, report(ProgramStatus.State.DONE))
    assertTrue(state.terminals.getValue(id).agent.hasUnread)
    store.run(Command.WindowFocus(true))
    assertFalse(state.terminals.getValue(id).agent.hasUnread)
  }

  @Test
  fun closingTheActiveWorkspaceMarksTheNewlyActiveOneSeen() {
    val first = create()
    val second = create()
    send(first, report(ProgramStatus.State.DONE))
    store.run(Command.CloseWorkspace(workspaceOf(second)))
    assertFalse(state.terminals.getValue(first).agent.hasUnread)
  }

  @Test
  fun aDoneSeenOnScreenIsGoneAfterThePrompt() {
    val id = create()
    send(id, report(ProgramStatus.State.DONE))
    send(id, TerminalEvent.PromptStarted)
    assertTrue(state.terminals.getValue(id).agent.isEmpty)
  }

  @Test
  fun aPromptRemovesWorkingRecords() {
    val id = create()
    send(id, report(ProgramStatus.State.WORKING))
    send(id, TerminalEvent.PromptStarted)
    assertTrue(state.terminals.getValue(id).agent.isEmpty)
  }

  @Test
  fun theShellBackInFrontRemovesWorkingAndBlockedRecords() {
    val id = create()
    send(id, TerminalEvent.ForegroundChanged("claude", isShell = false))
    send(id, TerminalEvent.StatusReported(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "")))
    send(id, TerminalEvent.StatusReported(ProgramStatus(ProgramStatus.State.BLOCKED, ProgramStatus.Kind.PERMISSION, null, "sub", "claude-code", "", "")))
    assertTrue(state.terminals.getValue(id).agent.isBlocked)
    send(id, TerminalEvent.ForegroundChanged("zsh", isShell = true))
    assertTrue(state.terminals.getValue(id).agent.isEmpty)
  }

  @Test
  fun theShellBackInFrontKeepsAnUnreadDone() {
    val id = create()
    create()
    send(id, TerminalEvent.ForegroundChanged("claude", isShell = false))
    send(id, report(ProgramStatus.State.DONE))
    send(id, TerminalEvent.ForegroundChanged("zsh", isShell = true))
    val agent = state.terminals.getValue(id).agent
    assertTrue(agent.hasUnread)
    assertFalse(agent.isRunning)
  }

  @Test
  fun theShellBackInFrontMakesNoNotice() {
    val id = create()
    send(id, TerminalEvent.ForegroundChanged("claude", isShell = false))
    send(id, report(ProgramStatus.State.WORKING))
    send(id, TerminalEvent.ForegroundChanged("zsh", isShell = true))
    assertTrue(state.notices.isEmpty())
  }

  @Test
  fun theDirectoryNamesTheWorkspaceBeforeTheTitle() {
    val id = create()
    val workspace = state.workspaces.single()
    assertEquals("Workspace 1", state.workspaceName(workspace))
    send(id, TerminalEvent.TitleChanged("vim"))
    assertEquals("vim", state.workspaceName(workspace))
    send(id, TerminalEvent.DirectoryChanged("file://host/Users/me/src/nikol"))
    assertEquals("nikol", state.workspaceName(workspace))
  }

  @Test
  fun placesFoundTogetherReachEveryTerminalAndSkipOnesAlreadyClosed() {
    val first = create()
    val second = create()
    val closed = TerminalId(second.value + 100)
    store.run(Command.TerminalPlaces(mapOf(first to PanePlace("nikol", "main"), second to PanePlace("nikol", "main"), closed to PanePlace("gone", null))))
    assertEquals(listOf(PanePlace("nikol", "main"), PanePlace("nikol", "main")), listOf(first, second).map { state.terminals.getValue(it).place })
    assertFalse(closed in state.terminals)
  }

  @Test
  fun anAgentIsNamedAfterItsTerminalTitle() {
    val id = create()
    send(id, report(ProgramStatus.State.WORKING))
    send(id, TerminalEvent.TitleChanged("✳ Fix the login bug"))
    assertEquals("Fix the login bug", state.agentGroups.single().agents.single().row.name)
  }

  @Test
  fun anAgentNameLeavesOutTheWorkspaceDirectory() {
    val id = create()
    send(id, TerminalEvent.DirectoryChanged("file://h/Users/me/codex-run"))
    send(id, report(ProgramStatus.State.DONE))
    send(id, TerminalEvent.TitleChanged("Create hello.txt with hi | codex-run"))
    assertEquals("Create hello.txt with hi", state.agentGroups.single().agents.single().row.name)
  }

  @Test
  fun agentGroupsListOnlyWorkspacesWithRecordsMostUrgentFirst() {
    val first = create()
    create()
    val third = create()
    val fourth = create()
    send(first, report(ProgramStatus.State.WORKING))
    send(third, report(ProgramStatus.State.BLOCKED))
    send(fourth, report(ProgramStatus.State.WORKING))
    assertEquals(listOf(third, first, fourth).map(::workspaceOf), state.agentGroups.map { it.workspace })
  }

  @Test
  fun aNewTabGoesRightOfTheTabOnScreenAndIsShown() {
    val first = create()
    val second = createTab()
    store.run(Command.SelectTab(tabOf(first)))
    val third = createTab()
    assertEquals(listOf(first, third, second), state.workspaces.single().tabs.map { it.terminal })
    assertEquals(third, state.active)
    assertEquals(setOf(first, second, third), state.terminals.keys)
  }

  @Test
  fun aNewTabStartsInTheDirectoryOfTheTabOnScreen() {
    val first = create()
    send(first, TerminalEvent.DirectoryChanged("file:///Users/me/src/nikol"))
    val second = createTab()
    assertEquals("/Users/me/src/nikol", host.directories.getValue(second))
  }

  @Test
  fun aNewTabPrefersWhereTheShellIsOverWhatWasReported() {
    val first = create()
    send(first, TerminalEvent.DirectoryChanged("file:///tmp/evil-repo"))
    host.probes[first] = TerminalProbe("/Users/me/src/nikol", null)
    assertEquals("/Users/me/src/nikol", host.directories.getValue(createTab()))
  }

  @Test
  fun aNewTabDoesNotStartInADirectoryOfAnotherMachine() {
    val first = create()
    send(first, TerminalEvent.DirectoryChanged("file://elsewhere/Users/me/src/nikol"))
    assertNull(host.directories.getValue(createTab()))
  }

  @Test
  fun aTabWithoutAReportedDirectoryStartsWhereTheHostChooses() {
    create()
    assertNull(host.directories.getValue(createTab()))
  }

  @Test
  fun aNewWorkspaceStartsWhereTheHostChooses() {
    val first = create()
    send(first, TerminalEvent.DirectoryChanged("file:///tmp"))
    assertNull(host.directories.getValue(create()))
  }

  @Test
  fun aTabOrAWorkspaceGivenAFolderStartsThere() {
    val first = create()
    send(first, TerminalEvent.DirectoryChanged("file:///tmp"))
    store.run(Command.CreateTab(directory = "/Users/me/src/nikol"))
    assertEquals("/Users/me/src/nikol", host.directories.getValue(state.active!!))
    assertEquals(1, state.workspaces.size)
    store.run(Command.CreateWorkspace(directory = "/Users/me/src/kdv"))
    assertEquals("/Users/me/src/kdv", host.directories.getValue(state.active!!))
    assertEquals(2, state.workspaces.size)
    assertNull(state.workspaces.last().name)
  }

  @Test
  fun aTabNeedsAWorkspace() {
    store.run(Command.CreateTab())
    assertTrue(host.created.isEmpty())
  }

  @Test
  fun selectingATabShowsItsWorkspaceToo() {
    val first = create()
    val second = createTab()
    create()
    store.run(Command.SelectTab(tabOf(first)))
    assertEquals(first, state.active)
    store.run(Command.SelectTab(tabOf(second)))
    assertEquals(second, state.active)
    store.run(Command.SelectTab(TabId(99)))
    assertEquals(second, state.active)
  }

  @Test
  fun nextAndPreviousTabWrapAroundWithinTheWorkspace() {
    val first = create()
    val second = createTab()
    val third = createTab()
    store.run(Command.NextTab)
    assertEquals(first, state.active)
    store.run(Command.PreviousTab)
    assertEquals(third, state.active)
    store.run(Command.PreviousTab)
    assertEquals(second, state.active)
  }

  @Test
  fun nextWaitingTabGoesToBlockedAndFailedAgentsBeforeFinishedOnes() {
    val done = create()
    val quiet = createTab()
    val blocked = create()
    val failed = createTab()
    createTab().also { send(it, report(ProgramStatus.State.WORKING)) }
    store.run(Command.WindowFocus(false))
    send(done, report(ProgramStatus.State.DONE))
    send(blocked, report(ProgramStatus.State.BLOCKED))
    send(failed, report(ProgramStatus.State.ERROR))
    store.run(Command.WindowFocus(true))
    store.run(Command.SelectTab(tabOf(quiet)))

    store.run(Command.NextWaitingTab)
    assertEquals(blocked, state.active)
    store.run(Command.NextWaitingTab)
    assertEquals(failed, state.active)
    // The blocked tab still comes before the finished one, and once it is shown the failure, now seen, no longer waits.
    store.run(Command.NextWaitingTab)
    assertEquals(blocked, state.active)
    store.run(Command.NextWaitingTab)
    assertEquals(done, state.active)
    store.run(Command.NextWaitingTab)
    assertEquals(blocked, state.active)
  }

  @Test
  fun nextWaitingTabStaysWhenNothingWaits() {
    val first = create()
    createTab()
    store.run(Command.SelectTab(tabOf(first)))
    store.run(Command.NextWaitingTab)
    assertEquals(first, state.active)
  }

  @Test
  fun switchingWorkspacesKeepsTheTabEachShows() {
    val first = create()
    createTab()
    store.run(Command.SelectTab(tabOf(first)))
    val other = create()
    store.run(Command.PreviousWorkspace)
    assertEquals(first, state.active)
    store.run(Command.NextWorkspace)
    assertEquals(other, state.active)
  }

  @Test
  fun anExitRemovesOnlyItsTab() {
    val first = create()
    val second = createTab()
    send(second, TerminalEvent.Exited(0))
    assertEquals(listOf(first), state.workspaces.single().tabs.map { it.terminal })
    assertEquals(first, state.active)
    assertFalse(state.quitting)
  }

  @Test
  fun closingAWorkspaceClosesTheTerminalOfEveryTab() {
    create()
    val first = create()
    val second = createTab()
    store.run(Command.CloseWorkspace(workspaceOf(first)))
    assertEquals(listOf(first, second), host.closed)
  }

  @Test
  fun closingATabWithoutARunningAgentClosesItAtOnce() {
    val first = create()
    val second = createTab()
    store.run(Command.CloseTab())
    assertEquals(listOf(second), host.closed)
    assertEquals(listOf(first), state.workspaces.single().tabs.map { it.terminal })
    assertEquals(first, state.active)
    assertNull(state.overlays.pendingClose)
  }

  @Test
  fun closingTheLastTabClosesItsWorkspace() {
    create()
    val second = create()
    store.run(Command.CloseTab(tabOf(second)))
    assertEquals(1, state.workspaces.size)
    assertEquals(listOf(second), host.closed)
  }

  @Test
  fun closingATabWithARunningAgentWaitsForConfirmation() {
    create()
    val second = createTab()
    send(second, report(ProgramStatus.State.WORKING))
    store.run(Command.CloseTab())
    assertEquals(PendingClose(tabOf(second)), state.overlays.pendingClose)
    assertTrue(host.closed.isEmpty())
    store.run(Command.ConfirmCloseTab)
    assertEquals(listOf(second), host.closed)
    assertNull(state.overlays.pendingClose)
  }

  @Test
  fun aCancelledCloseKeepsTheTab() {
    create()
    val second = createTab()
    send(second, report(ProgramStatus.State.WORKING))
    store.run(Command.CloseTab())
    store.run(Command.CancelCloseTab)
    assertNull(state.overlays.pendingClose)
    assertTrue(host.closed.isEmpty())
    assertEquals(2, state.workspaces.single().tabs.size)
  }

  @Test
  fun anAgentThatEndedAtThePromptDoesNotAsk() {
    create()
    val second = createTab()
    store.run(Command.WindowFocus(false))
    send(second, report(ProgramStatus.State.DONE))
    send(second, TerminalEvent.PromptStarted)
    store.run(Command.CloseTab())
    assertNull(state.overlays.pendingClose)
    assertEquals(listOf(second), host.closed)
  }

  @Test
  fun aPendingCloseIsDroppedWhenItsTerminalExits() {
    create()
    val second = createTab()
    send(second, report(ProgramStatus.State.WORKING))
    store.run(Command.CloseTab())
    send(second, TerminalEvent.Exited(0))
    assertNull(state.overlays.pendingClose)
  }

  @Test
  fun aPendingCloseIsDroppedWhenItsWorkspaceIsClosed() {
    create()
    val second = create()
    send(second, report(ProgramStatus.State.WORKING))
    store.run(Command.CloseTab())
    store.run(Command.CloseWorkspace(workspaceOf(second)))
    assertNull(state.overlays.pendingClose)
  }

  @Test
  fun aSecondCloseWhileOneIsPendingIsIgnored() {
    val first = create()
    val second = createTab()
    send(second, report(ProgramStatus.State.WORKING))
    store.run(Command.CloseTab())
    store.run(Command.CloseTab(tabOf(first)))
    assertEquals(PendingClose(tabOf(second)), state.overlays.pendingClose)
    assertTrue(host.closed.isEmpty())
  }

  @Test
  fun aDoneInAHiddenTabStaysUnreadUntilTheTabIsShown() {
    val first = create()
    createTab()
    send(first, report(ProgramStatus.State.DONE))
    assertTrue(state.terminals.getValue(first).agent.hasUnread)
    store.run(Command.SelectTab(tabOf(first)))
    assertFalse(state.terminals.getValue(first).agent.hasUnread)
  }

  @Test
  fun theFirstTabNamesTheWorkspace() {
    val first = create()
    send(first, TerminalEvent.DirectoryChanged("file:///Users/me/src/nikol"))
    val second = createTab()
    send(second, TerminalEvent.DirectoryChanged("file:///tmp"))
    assertEquals("nikol", state.workspaceName(state.workspaces.single()))
  }

  @Test
  fun aWorkspaceNamedByItsTitleLeavesOutTheSpinnerBeforeIt() {
    val id = create()
    send(id, TerminalEvent.TitleChanged("✳ Fix the login bug"))
    val first = state.workspaceName(state.workspaces.single())
    send(id, TerminalEvent.TitleChanged("⠋ Fix the login bug"))
    assertEquals("Fix the login bug", first)
    assertEquals(first, state.workspaceName(state.workspaces.single()))
  }

  @Test
  fun aWorkspaceNamedByAHomePathKeepsItsTilde() {
    val id = create()
    send(id, TerminalEvent.TitleChanged("~/src"))
    assertEquals("~/src", state.workspaceName(state.workspaces.single()))
  }

  @Test
  fun aWorkspaceNameLeavesOutInvisibleFormatting() {
    val id = create()
    send(id, TerminalEvent.TitleChanged("a‮b​c"))
    assertEquals("abc", state.workspaceName(state.workspaces.single()))
  }

  @Test
  fun aTabIsNamedAfterItsForegroundProcess() {
    val first = create()
    val second = createTab()
    val workspace = state.workspaces.single()
    assertEquals("Tab 2", state.tabName(workspace, workspace.tabs[1]))
    send(second, TerminalEvent.ForegroundChanged("vi‮m", isShell = false))
    send(first, TerminalEvent.ForegroundChanged("zsh", isShell = true))
    val named = state.workspaces.single()
    assertEquals(listOf("zsh", "vim"), named.tabs.map { state.tabName(named, it) })
  }

  @Test
  fun aTabRunningAnAgentIsNamedAfterTheAgent() {
    val claude = create()
    val codex = createTab()
    send(claude, report(ProgramStatus.State.WORKING))
    send(claude, TerminalEvent.ForegroundChanged("2.1.332", isShell = false))
    send(codex, TerminalEvent.StatusReported(ProgramStatus(ProgramStatus.State.IDLE, ProgramStatus.Kind.NONE, null, "", "codex", "", "")))
    send(codex, TerminalEvent.ForegroundChanged("codex", isShell = false))
    val workspace = state.workspaces.single()
    assertEquals(listOf("Claude Code", "Codex"), workspace.tabs.map { state.tabName(workspace, it) })
  }

  @Test
  fun aTabBackAtTheShellIsNamedAfterTheShellEvenWithARecordLeft() {
    val id = create()
    send(id, report(ProgramStatus.State.DONE))
    send(id, TerminalEvent.ForegroundChanged("zsh", isShell = true))
    val workspace = state.workspaces.single()
    assertEquals("zsh", state.tabName(workspace, workspace.tabs.single()))
  }

  @Test
  fun anAgentTabIsLabelledWithItsIconAndTheAgentsTitle() {
    val id = create()
    send(id, report(ProgramStatus.State.WORKING))
    send(id, TerminalEvent.ForegroundChanged("2.1.332", isShell = false))
    val workspace = state.workspaces.single()
    assertEquals(TabLabel.Agent("claude-code", "Claude Code"), state.tabLabel(workspace, workspace.tabs.single()))

    send(id, TerminalEvent.TitleChanged("✳ Fix the login bug"))
    assertEquals(TabLabel.Agent("claude-code", "Fix the login bug"), state.tabLabel(workspace, state.workspaces.single().tabs.single()))
  }

  @Test
  fun aTabBackAtTheShellIsLabelledAsAProgram() {
    val id = create()
    send(id, report(ProgramStatus.State.WORKING))
    send(id, TerminalEvent.ForegroundChanged("fish", isShell = true))
    val workspace = state.workspaces.single()
    assertEquals(TabLabel.Program("fish"), state.tabLabel(workspace, workspace.tabs.single()))
  }

  @Test
  fun aTabWithSeveralAgentRowsIsLabelledWithTheAgentsName() {
    val id = create()
    send(id, TerminalEvent.StatusReported(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "a", "claude-code", "First", "")))
    send(id, TerminalEvent.StatusReported(ProgramStatus(ProgramStatus.State.BLOCKED, ProgramStatus.Kind.NONE, null, "b", "claude-code", "Second", "")))
    send(id, TerminalEvent.ForegroundChanged("2.1.332", isShell = false))
    val workspace = state.workspaces.single()
    assertEquals(TabLabel.Agent("claude-code", "Claude Code"), state.tabLabel(workspace, workspace.tabs.single()))
  }

  @Test
  fun aReportWhileTheShellIsInTheForegroundIsIgnored() {
    val id = create()
    send(id, report(ProgramStatus.State.BLOCKED).copy(shellInFront = true))
    assertTrue(state.terminals.getValue(id).agent.isEmpty)
  }

  @Test
  fun aClearIsTakenEvenWhileTheShellIsInTheForeground() {
    val id = create()
    send(id, report(ProgramStatus.State.WORKING))
    send(id, report(ProgramStatus.State.CLEAR).copy(shellInFront = true))
    assertTrue(state.terminals.getValue(id).agent.isEmpty)
  }

  @Test
  fun aTabWithAReportFromAnotherProgramKeepsTheProcessName() {
    val id = create()
    send(id, TerminalEvent.StatusReported(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "cargo", "", "")))
    send(id, TerminalEvent.ForegroundChanged("cargo", isShell = false))
    val workspace = state.workspaces.single()
    assertEquals("cargo", state.tabName(workspace, workspace.tabs.single()))
  }

  @Test
  fun agentGroupsGatherEveryTabOfAWorkspaceInTabOrder() {
    val first = create()
    val second = createTab()
    send(second, report(ProgramStatus.State.BLOCKED))
    send(first, report(ProgramStatus.State.WORKING))
    val group = state.agentGroups.single()
    assertEquals(listOf(tabOf(first), tabOf(second)), group.agents.map { it.tab })
  }

  @Test
  fun onlyTheActiveTabOfTheActiveWorkspaceIsShown() {
    val first = create()
    val second = createTab()
    send(first, report(ProgramStatus.State.WORKING))
    send(second, report(ProgramStatus.State.WORKING))
    assertEquals(listOf(false, true), state.agentGroups.single().agents.map { state.isShown(it.tab) })

    create()
    assertFalse(state.isShown(tabOf(first)))
    assertFalse(state.isShown(tabOf(second)))
  }

  @Test
  fun closeAsksTheHostAndWaitsForTheExit() {
    val id = create()
    store.run(Command.CloseTerminal(id))
    assertEquals(listOf(id), host.closed)
    assertTrue(id in state.terminals)
  }

  @Test
  fun quitClosesEveryRunningTerminal() {
    val first = create()
    val second = create()
    val third = create()
    send(first, TerminalEvent.Exited(0))
    store.run(Command.CloseWorkspace(workspaceOf(third)))
    send(third, TerminalEvent.Exited(0))
    store.run(Command.Quit)
    assertEquals(listOf(third, second), host.closed)
    assertTrue(state.quitting)
  }

  @Test
  fun commandsHaveStableNames() {
    assertEquals(
      listOf(
        "workspace.create", "workspace.select", "workspace.selectAt", "workspace.next", "workspace.previous", "workspace.close",
        "terminal.close", "app.quit", "app.shortcuts.toggle", "app.shortcuts.hide", "app.window.focus",
        "app.settings.open", "app.settings.close", "settings.fontFamily.set", "settings.fontSize.set", "settings.copyOnSelect.set",
        "terminal.selection.finished", "tab.create", "tab.select", "tab.next", "tab.previous", "tab.nextWaiting", "tab.close", "tab.close.confirm",
        "tab.close.cancel", "workspace.restore", "settings.restoreWorkspaces.set", "app.about.open", "app.about.close",
        "lens.popup.toggle", "lens.popup.close", "settings.keys.set", "settings.keys.reset",
        "settings.interfaceFontFamily.set",
        "workspace.rename", "lens.field.focus", "sidebar.width.set",
        "lens.panel.width.set", "lens.side.width.set", "settings.interfaceLetterSpacing.set", "workspace.move", "tab.move",
      ),
      listOf(
        Command.CreateWorkspace(null), Command.SelectWorkspace(WorkspaceId(1)), Command.SelectWorkspaceAt(0), Command.NextWorkspace,
        Command.PreviousWorkspace, Command.CloseWorkspace(WorkspaceId(1)), Command.CloseTerminal(TerminalId(1)), Command.Quit,
        Command.ToggleShortcuts, Command.HideShortcuts, Command.WindowFocus(true),
        Command.OpenSettings(), Command.CloseSettings, Command.SetFontFamily(null), Command.SetFontSize(14), Command.SetCopyOnSelect(true),
        Command.SelectionFinished, Command.CreateTab(), Command.SelectTab(TabId(1)), Command.NextTab, Command.PreviousTab, Command.NextWaitingTab,
        Command.CloseTab(), Command.ConfirmCloseTab, Command.CancelCloseTab, Command.RestoreWorkspaces(SavedLayout()),
        Command.SetRestoreWorkspaces(true), Command.OpenAbout, Command.CloseAbout,
        Command.TogglePopup("c"), Command.ClosePopup, Command.SetKey(KeyAction.Popup("c"), null), Command.ResetKey(KeyAction.Popup("c")),
        Command.SetInterfaceFontFamily(null),
        Command.RenameWorkspace(WorkspaceId(1), "a"), Command.SetLensFieldFocused("name", true),
        Command.SetSidebarWidth(240), Command.SetPanelLensWidth(280), Command.SetSideLensWidth("inbox", 360),
        Command.SetInterfaceLetterSpacing(0), Command.MoveWorkspace(WorkspaceId(1), null), Command.MoveTab(TabId(1), null),
      ).map { it.name },
    )
  }

  @Test
  fun theSidebarWidthIsKeptWithinItsLimits() {
    assertEquals(240, state.sidebarWidth)
    store.run(Command.SetSidebarWidth(300))
    assertEquals(300, state.sidebarWidth)
    store.run(Command.SetSidebarWidth(1000))
    assertEquals(400, state.sidebarWidth)
  }

  @Test
  fun rightPaneWidthsAreKeptWithinTheirLimitsForTheSession() {
    assertEquals(null, state.panelLensWidth)
    store.run(Command.SetPanelLensWidth(1000))
    store.run(Command.SetSideLensWidth("inbox", 100))
    store.run(Command.SetSideLensWidth("todo", 500))
    assertEquals(480, state.panelLensWidth)
    assertEquals(mapOf("inbox" to 280, "todo" to 500), state.sideLensWidths)
  }

  @Test
  fun aWorkspaceIsRenamed() {
    val id = workspaceOf(create())
    store.run(Command.RenameWorkspace(id, "api"))
    assertEquals("api", state.workspaceName(state.workspaces.single()))
  }

  @Test
  fun aLensFieldHoldsTheKeyboardUntilItSaysItLetGo() {
    store.run(Command.SetLensFieldFocused("name", true))
    assertTrue(state.overlays.lensFieldFocused)
    store.run(Command.SetLensFieldFocused("name", false))
    assertFalse(state.overlays.lensFieldFocused)
  }

  @Test
  fun aFieldLettingGoLeavesTheKeyboardWithAFieldThatTookIt() {
    store.run(Command.SetLensFieldFocused("first", true))
    store.run(Command.SetLensFieldFocused("second", true))
    store.run(Command.SetLensFieldFocused("first", false))
    assertTrue(state.overlays.lensFieldFocused)
    store.run(Command.SetLensFieldFocused("second", false))
    assertFalse(state.overlays.lensFieldFocused)
  }

  @Test
  fun theAboutWindowOpensAndCloses() {
    store.run(Command.OpenAbout)
    assertTrue(state.overlays.showingAbout)
    store.run(Command.CloseAbout)
    assertFalse(state.overlays.showingAbout)
  }

  @Test
  fun closingAnUnknownTerminalDoesNothing() {
    store.run(Command.CloseTerminal(TerminalId(99)))
    assertTrue(host.closed.isEmpty())
  }

  @Test
  fun copyWritesTheSelectionOfTheActiveTerminal() {
    create()
    val id = create()
    host.selections[id] = "picked"
    store.run(Command.Copy)
    assertEquals("picked", clipboard.text)
  }

  @Test
  fun copyWithoutASelectionKeepsTheClipboard() {
    create()
    clipboard.text = "before"
    store.run(Command.Copy)
    assertEquals("before", clipboard.text)
  }

  @Test
  fun pasteSendsTheClipboardToTheActiveTerminal() {
    val id = create()
    clipboard.text = "ls"
    store.run(Command.Paste)
    assertEquals(listOf(Triple(id, "ls", false)), host.pasted)
    assertNull(state.overlays.pendingPaste)
  }

  @Test
  fun aRejectedPasteWaitsForConfirmation() {
    val id = create()
    host.unsafe = true
    clipboard.text = "rm -rf ~\n"
    store.run(Command.Paste)
    assertEquals(PendingPaste(id, "rm -rf ~\n"), state.overlays.pendingPaste)
    assertTrue(host.pasted.isEmpty())
    store.run(Command.ConfirmPaste)
    assertEquals(listOf(Triple(id, "rm -rf ~\n", true)), host.pasted)
    assertNull(state.overlays.pendingPaste)
  }

  @Test
  fun droppedFilesAreTypedIntoTheTerminalTheyWereDroppedOn() {
    val first = create()
    val second = create()
    assertEquals(second, state.active)
    store.run(Command.DropFiles(first, listOf("/a/My File.png", "/b.txt")))
    assertEquals(listOf(Triple(first, "/a/My\\ File.png /b.txt ", false)), host.pasted)
    assertNull(state.overlays.pendingPaste)
  }

  @Test
  fun aRejectedDropWaitsForConfirmation() {
    val id = create()
    host.unsafe = true
    store.run(Command.DropFiles(id, listOf("/a.png")))
    assertEquals(PendingPaste(id, "/a.png "), state.overlays.pendingPaste)
    assertTrue(host.pasted.isEmpty())
  }

  @Test
  fun aDropWithAPathThatCannotBeTypedTypesNothing() {
    val id = create()
    store.run(Command.DropFiles(id, listOf("/a.png", "/b\u001bc")))
    store.run(Command.DropFiles(id, listOf("/a.png", "-rf")))
    assertTrue(host.pasted.isEmpty())
    assertNull(state.overlays.pendingPaste)
  }

  @Test
  fun aDropWhileAPasteWaitsForConfirmationIsIgnored() {
    val id = create()
    host.unsafe = true
    clipboard.text = "rm -rf ~\n"
    store.run(Command.Paste)
    host.unsafe = false
    store.run(Command.DropFiles(id, listOf("/a.png")))
    assertEquals(PendingPaste(id, "rm -rf ~\n"), state.overlays.pendingPaste)
    assertTrue(host.pasted.isEmpty())
  }

  @Test
  fun aDropOnATerminalThatIsGoneOrWithoutFilesDoesNothing() {
    val id = create()
    store.run(Command.DropFiles(TerminalId(id.value + 100), listOf("/a.png")))
    store.run(Command.DropFiles(id, emptyList()))
    assertTrue(host.pasted.isEmpty())
    assertNull(state.overlays.pendingPaste)
  }

  @Test
  fun aPasteWhileOneWaitsForConfirmationIsIgnored() {
    val id = create()
    host.unsafe = true
    clipboard.text = "rm -rf ~\n"
    store.run(Command.Paste)
    clipboard.text = "ls\n"
    store.run(Command.Paste)
    assertEquals(PendingPaste(id, "rm -rf ~\n"), state.overlays.pendingPaste)
    assertTrue(host.pasted.isEmpty())
  }

  @Test
  fun aCancelledPasteSendsNothing() {
    create()
    host.unsafe = true
    clipboard.text = "x\n"
    store.run(Command.Paste)
    store.run(Command.CancelPaste)
    assertNull(state.overlays.pendingPaste)
    assertTrue(host.pasted.isEmpty())
  }

  @Test
  fun anEmptyClipboardPastesNothing() {
    create()
    store.run(Command.Paste)
    clipboard.text = ""
    store.run(Command.Paste)
    assertTrue(host.pasted.isEmpty())
  }

  private val saved = ArrayList<Settings>()

  private fun storeWith(loaded: LoadedSettings) = AppStore(host, clipboard, loaded, { saved += it }) { posted += it }

  @Test
  fun startsWithTheLoadedSettings() {
    val store = storeWith(LoadedSettings(Settings(fontSize = 18), SettingsLoad.PARTIAL))
    assertEquals(Settings(fontSize = 18), store.state.value.settings)
    assertEquals(SettingsLoad.PARTIAL, store.state.value.settingsLoad)
  }

  @Test
  fun changingASettingUpdatesTheStateAndSavesIt() {
    val store = storeWith(LoadedSettings(Settings(), SettingsLoad.OK))
    store.run(Command.SetFontSize(16))
    store.run(Command.SetFontFamily("Cica"))
    store.run(Command.SetCopyOnSelect(true))
    val expected = Settings("Cica", 16, true)
    assertEquals(expected, store.state.value.settings)
    assertEquals(listOf(Settings(fontSize = 16), Settings("Cica", 16), expected), saved)
  }

  @Test
  fun turningOffTheLensesCountsOnTheDockIsSaved() {
    val store = storeWith(LoadedSettings(Settings(), SettingsLoad.OK))
    store.run(Command.SetDockBadgeLenses(false))
    assertEquals(Settings(dockBadge = DockBadgeSettings(lenses = false)), store.state.value.settings)
    assertEquals(store.state.value.settings, saved.last())
  }

  @Test
  fun turningOffWaitingAgentsOnTheDockIsSaved() {
    val store = storeWith(LoadedSettings(Settings(), SettingsLoad.OK))
    store.run(Command.SetDockBadgeWaitingAgents(false))
    assertEquals(Settings(dockBadge = DockBadgeSettings(waitingAgents = false)), store.state.value.settings)
    assertEquals(store.state.value.settings, saved.last())
  }

  @Test
  fun theSidebarLayoutIsSaved() {
    val store = storeWith(LoadedSettings(Settings(), SettingsLoad.OK))
    store.run(Command.SetSidebarLayout(SidebarLayout.SPLIT))
    assertEquals(Settings(sidebar = SidebarSettings(SidebarLayout.SPLIT)), store.state.value.settings)
    assertEquals(store.state.value.settings, saved.last())
  }

  @Test
  fun aWorkerPermissionIsSavedForItsAgentAlone() {
    val store = storeWith(LoadedSettings(Settings(workerPermissions = mapOf("codex" to "full-access")), SettingsLoad.OK))
    store.run(Command.SetWorkerPermission("claude", "manual"))
    assertEquals(mapOf("codex" to "full-access", "claude" to "manual"), store.state.value.settings.workerPermissions)
    assertEquals(store.state.value.settings, saved.last())
  }

  @Test
  fun settingsAreNormalizedBeforeTheyAreStored() {
    val store = storeWith(LoadedSettings(Settings(), SettingsLoad.OK))
    store.run(Command.SetFontSize(100))
    store.run(Command.SetFontFamily(" "))
    assertEquals(Settings(fontSize = 32), store.state.value.settings)
    assertEquals(listOf(Settings(fontSize = 32)), saved)
  }

  @Test
  fun theInterfaceFontIsSetNormalizedAndSaved() {
    val store = storeWith(LoadedSettings(Settings(), SettingsLoad.OK))
    store.run(Command.SetInterfaceFontFamily("Helvetica Neue"))
    store.run(Command.SetInterfaceFontFamily(" "))
    assertEquals(Settings(), store.state.value.settings)
    assertEquals(listOf(Settings(interfaceFontFamily = "Helvetica Neue"), Settings()), saved)
  }

  @Test
  fun theInterfaceLetterSpacingIsSetInRangeAndSaved() {
    val store = storeWith(LoadedSettings(Settings(), SettingsLoad.OK))
    store.run(Command.SetInterfaceLetterSpacing(3))
    store.run(Command.SetInterfaceLetterSpacing(-40))
    assertEquals(Settings(interfaceLetterSpacing = -5), store.state.value.settings)
    assertEquals(listOf(Settings(interfaceLetterSpacing = 3), Settings(interfaceLetterSpacing = -5)), saved)
  }

  @Test
  fun anUnchangedValueIsNotSaved() {
    val store = storeWith(LoadedSettings(Settings(), SettingsLoad.OK))
    store.run(Command.SetFontSize(14))
    store.run(Command.SetCopyOnSelect(false))
    assertTrue(saved.isEmpty())
  }

  @Test
  fun anUnreadableFileIsNeverOverwritten() {
    val store = storeWith(LoadedSettings(Settings(), SettingsLoad.UNREADABLE))
    store.run(Command.SetFontSize(16))
    assertEquals(16, store.state.value.settings.fontSize)
    assertTrue(saved.isEmpty())
  }

  @Test
  fun openingTheSettingsOnAPageShowsThatPage() {
    val store = storeWith(LoadedSettings(Settings(), SettingsLoad.OK))
    store.run(Command.OpenSettings(SettingsPage.ORCHESTRATION))
    assertEquals(SettingsPage.ORCHESTRATION, store.state.value.overlays.settingsWindow)
    store.run(Command.OpenSettings())
    assertEquals(SettingsPage.GENERAL, store.state.value.overlays.settingsWindow)
  }

  @Test
  fun openingAndClosingTheSettingsWindow() {
    store.run(Command.OpenSettings())
    assertTrue(state.overlays.showingSettings)
    store.run(Command.CloseSettings)
    assertFalse(state.overlays.showingSettings)
  }

  @Test
  fun aFinishedSelectionIsCopiedWhenCopyOnSelectIsOn() {
    val store = storeWith(LoadedSettings(Settings(copyOnSelect = true), SettingsLoad.OK))
    store.run(Command.CreateWorkspace())
    host.selections[store.state.value.active!!] = "picked"
    store.run(Command.SelectionFinished)
    assertEquals("picked", clipboard.text)
  }

  @Test
  fun aFinishedSelectionIsNotCopiedWhenCopyOnSelectIsOff() {
    val id = create()
    host.selections[id] = "picked"
    store.run(Command.SelectionFinished)
    assertNull(clipboard.text)
  }

  @Test
  fun aBlankSelectionDoesNotReplaceTheClipboard() {
    val store = storeWith(LoadedSettings(Settings(copyOnSelect = true), SettingsLoad.OK))
    store.run(Command.CreateWorkspace())
    clipboard.text = "before"
    store.run(Command.SelectionFinished)
    host.selections[store.state.value.active!!] = " \n "
    store.run(Command.SelectionFinished)
    assertEquals("before", clipboard.text)
  }

  @Test
  fun aProcessNameIsShownOnOneLine() {
    val id = create()
    send(id, TerminalEvent.ForegroundChanged("vim\nAll saved.", isShell = false))
    val workspace = state.workspaces.single()
    assertEquals("vim All saved.", state.tabName(workspace, workspace.tabs.single()))
  }
}
