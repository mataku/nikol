package io.github.mataku.nikol.mod.app

import io.github.mataku.nikol.input.PopupMod
import io.github.mataku.nikol.input.keyMap
import io.github.mataku.nikol.mod.ModKey
import io.github.mataku.nikol.mod.ModState
import io.github.mataku.nikol.settings.KeyBinding
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SidebarLayout
import io.github.mataku.nikol.settings.SidebarSettings
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import io.github.mataku.nikol.mod.ModTab
import io.github.mataku.nikol.mod.ModWorkspace

import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.delegation.AgentRun
import io.github.mataku.nikol.delegation.RunId
import io.github.mataku.nikol.git.PanePlace
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Axis
import io.github.mataku.nikol.state.Split
import io.github.mataku.nikol.state.SplitNode
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.Tab
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.Workspace
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.persist.AGENT_TITLE_LIMIT
import io.github.mataku.nikol.persist.SavedAgent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.assertNull

class AppModStateTest {
  private val state = AppState(
    terminals = mapOf(
      TerminalId(1) to TerminalInfo(title = "⠋ fixing", directory = "/Users/me/nikol", process = "fish"),
      TerminalId(2) to TerminalInfo(directory = "/Users/me/dotfiles", process = "vim", foregroundIsShell = false),
    ),
    workspaces = listOf(Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1)), Tab(TabId(2), TerminalId(2))), activeTab = TabId(2))),
    activeWorkspace = WorkspaceId(1),
  )

  @Test
  fun showsWorkspacesAndTabsAsTheSidebarNamesThem() {
    assertEquals(
      ModState(
        workspaces = listOf(
          ModWorkspace(
            1,
            "nikol",
            active = true,
            tabs = listOf(
              ModTab(1, "fish", "/Users/me/nikol", active = false, agents = emptyList(), session = null, group = 1, shown = false),
              ModTab(2, "vim", "/Users/me/dotfiles", active = true, agents = emptyList(), session = null, group = 2, shown = true),
            ),
          ),
        ),
        focused = true,
      ),
      modState(state).copy(keys = emptyList()),
    )
  }

  @Test
  fun panesOfASplitTabShareTheirGroupAndAreAllShown() {
    val root = SplitNode.Branch(Axis.HORIZONTAL, 0.5f, SplitNode.Leaf(TabId(2)), SplitNode.Leaf(TabId(1)))
    val split = state.copy(workspaces = state.workspaces.map { it.copy(splits = listOf(Split(root, TabId(2)))) })
    val tabs = modState(split).workspaces.single().tabs
    assertEquals(listOf(2, 2), tabs.map { it.group })
    assertEquals(listOf(true, true), tabs.map { it.shown })
    assertEquals(listOf(false, true), tabs.map { it.active })
  }

  @Test
  fun eachTabCarriesThePlaceAndBranchItsHeaderShows() {
    val placed = state.copy(terminals = state.terminals + (TerminalId(1) to TerminalInfo(place = PanePlace("nikol", "feature/\u200Bx"))))
    val tab = modState(placed).workspaces.single().tabs.first()
    assertEquals("nikol" to "feature/x", tab.place to tab.branch)
  }

  // Claude Code turns a spinner in front of its topic; the agent's name, which the title feeds, must not change with it.
  @Test
  fun aTurningSpinnerInTheTitleLeavesTheStateEqual() {
    val working = AgentRecords().report(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""), 1)
    fun titled(title: String) = state.copy(
      terminals = state.terminals + (TerminalId(1) to state.terminals.getValue(TerminalId(1)).copy(title = title, agent = working, foregroundIsShell = false)),
    )
    val states = listOf("⠋ fixing the build", "⠙ fixing the build", "✳ fixing the build").map { modState(titled(it)) }

    assertEquals("fixing the build", states.first().workspaces.single().tabs.first().agents.single().name)
    assertEquals(1, states.distinct().size)
  }

  @Test
  fun anAgentCarriesWhenItEnteredItsStateAndTheAgentsUnderIt() {
    fun status(id: String, state: ProgramStatus.State) = ProgramStatus(state, ProgramStatus.Kind.NONE, null, id, "claude-code", "", "")
    val records = AgentRecords()
      .report(status("", ProgramStatus.State.IDLE), 1, at = 1_000)
      .report(status("task", ProgramStatus.State.WORKING), 2, at = 2_000)
    val agented = state.copy(terminals = state.terminals + (TerminalId(1) to state.terminals.getValue(TerminalId(1)).copy(agent = records, foregroundIsShell = false)))

    val agent = modState(agented).workspaces.single().tabs.first().agents.single()

    assertEquals(1_000L, agent.since)
    assertEquals(listOf("working" to 2_000L), agent.children.map { it.status to it.since })
  }

  @Test
  fun aWorkerNamesTheTabOfTheAgentThatStartedItAndThatTabCountsItsIdleWorkers() {
    val worker = Tab(TabId(3), TerminalId(3))
    val run = AgentRun(RunId(7), "codex", TabId(3), TerminalId(3), "/runs/7", reportsStatus = true, phaseSince = 0, lastState = ProgramStatus.State.DONE, workspace = WorkspaceId(1), caller = TabId(1))
    val withWorker = state.copy(
      terminals = state.terminals + (TerminalId(3) to TerminalInfo(directory = "/Users/me/nikol")),
      workspaces = state.workspaces.map { it.copy(tabs = it.tabs + worker) },
      runs = mapOf(run.id to run),
    )

    val tabs = modState(withWorker).workspaces.single().tabs

    assertEquals(listOf(null, null, 1), tabs.map { it.startedBy })
    assertEquals(listOf(1, 0, 0), tabs.map { it.idleWorkers })
    assertEquals("codex", tabs.last().app)
  }

  // The sidebar fills the line of the worker shown over its caller, as the user sees that worker rather than the caller's panes.
  @Test
  fun aWorkerShownOverItsCallerIsShown() {
    val worker = Tab(TabId(3), TerminalId(3))
    val run = AgentRun(RunId(7), "codex", TabId(3), TerminalId(3), "/runs/7", reportsStatus = true, phaseSince = 0, lastState = ProgramStatus.State.DONE, workspace = WorkspaceId(1), caller = TabId(1))
    val showing = state.copy(
      terminals = state.terminals + (TerminalId(3) to TerminalInfo(directory = "/Users/me/nikol")),
      workspaces = state.workspaces.map { it.copy(tabs = it.tabs + worker) },
      runs = mapOf(run.id to run),
      shownWorker = TabId(3),
    )

    assertTrue(modState(showing).workspaces.single().tabs.single { it.id == 3 }.shown)
  }

  // A sidebar mod's manifest may ask for its layout, which then wins over the settings.
  @Test
  fun theSidebarLayoutIsTheSettingsUnlessTheSidebarModAsksForAnother() {
    assertEquals("split", modState(state).sidebar.layout)
    assertEquals("nested", modState(state.copy(settings = Settings(sidebar = SidebarSettings(SidebarLayout.NESTED)))).sidebar.layout)
    assertEquals("nested", modState(state, sidebarLayout = "nested").sidebar.layout)
  }

  @Test
  fun carriesTheSessionIdOfTheAgentInATab() {
    val id = "7a9412ae-d34d-4fa9-9053-1dcc88c96070"
    val tabs = modState(state) { terminal, _ -> if (terminal == TerminalId(2)) id else null }.workspaces.single().tabs
    assertEquals(listOf(null, id), tabs.map { it.session })
  }

  // A mod builds file paths from the id, so anything else, such as "../x", never reaches it.
  @Test
  fun leavesOutASessionIdOfAnotherShape() {
    val tabs = modState(state) { _, _ -> "../secret" }.workspaces.single().tabs
    assertEquals(listOf(null, null), tabs.map { it.session })
  }

  @Test
  fun aModMaySelectAWorkspaceOrATab() {
    assertEquals(Command.SelectWorkspace(WorkspaceId(2)), modCommand("workspace.select", """{"id":2}"""))
    assertEquals(Command.SelectTab(TabId(5)), modCommand("tab.select", """{"id":5}"""))
    assertEquals(Command.ClosePopup, modCommand("mod.popup.close", "{}"))
  }

  @Test
  fun aModMayRunWhatTheUserRunsByKeyWithoutLosingWork() {
    assertEquals(Command.ToggleShortcuts, modCommand("app.shortcuts.toggle", "{}"))
    assertEquals(Command.OpenSettings(), modCommand("app.settings.open", "{}"))
    assertEquals(Command.CreateTab(), modCommand("tab.create", "{}"))
    assertEquals(Command.CreateWorkspace(), modCommand("workspace.create", "{}"))
    assertEquals(Command.NextWorkspace, modCommand("workspace.next", "{}"))
    assertEquals(Command.PreviousWorkspace, modCommand("workspace.previous", "{}"))
    assertEquals(Command.TogglePopup("containers"), modCommand("mod.popup.toggle", """{"id":"containers"}"""))
    assertNull(modCommand("mod.popup.toggle", "{}"))
  }

  @Test
  fun aModMayPutTextOnTheClipboard() {
    assertEquals(Command.WriteClipboard("https://github.com/o/r/pull/1"), modCommand("clipboard.write", """{"text":"https://github.com/o/r/pull/1"}"""))
    assertNull(modCommand("clipboard.write", """{"text":3}"""))
    assertNull(modCommand("clipboard.write", "{}"))
  }

  @Test
  fun aModAnsweringTheUserMayCloseOrRenameWhatItShows() {
    assertEquals(Command.CloseWorkspace(WorkspaceId(2)), modCommand("workspace.close", """{"id":2}""", byUser = true))
    assertEquals(Command.CloseTab(TabId(5)), modCommand("tab.close", """{"id":5}""", byUser = true))
    assertEquals(Command.RenameWorkspace(WorkspaceId(2), "api"), modCommand("workspace.rename", """{"id":2,"name":"api"}""", byUser = true))
    assertEquals(Command.CloseIdleWorkers(TabId(5)), modCommand("agent.run.closeIdle", """{"id":5}""", byUser = true))
  }

  // A timer or a state change is no act of the user's, and closing a workspace stops its programs without asking.
  @Test
  fun closingOrRenamingIsRefusedOutsideTheUsersClickOrKey() {
    assertNull(modCommand("workspace.close", """{"id":2}"""))
    assertNull(modCommand("tab.close", """{"id":5}"""))
    assertNull(modCommand("workspace.rename", """{"id":2,"name":"api"}"""))
    assertNull(modCommand("agent.run.closeIdle", """{"id":5}"""))
  }

  @Test
  fun closingOrRenamingNeedsWhatToActOn() {
    assertNull(modCommand("tab.close", "{}", byUser = true))
    assertNull(modCommand("workspace.close", """{"id":"x"}""", byUser = true))
    assertNull(modCommand("workspace.rename", """{"id":2}""", byUser = true))
    assertNull(modCommand("workspace.rename", """{"id":2,"name":3}""", byUser = true))
  }

  private val session = "3ebfc2a0-dbc3-4249-8cba-0368c2577591"

  private fun resume(args: String, byUser: Boolean = true) = modCommand("agent.resume", args, byUser, mod = "History")

  @Test
  fun aModAnsweringTheUserMayResumeAnAgentsSession() {
    assertEquals(
      Command.ResumeAgent(SavedAgent("claude-code", session, title = "Fix the build"), "/Users/me/src/nikol", WorkspaceId(2), "History"),
      resume("""{"app":"claude-code","session":"$session","directory":"/Users/me/src/nikol","workspace":2,"title":"Fix the build"}"""),
    )
    assertEquals(
      Command.ResumeAgent(SavedAgent("codex", session), "/Users/me", null, "History"),
      resume("""{"app":"codex","session":"$session","directory":"/Users/me","workspace":null}"""),
    )
  }

  // Started from a timer or a new state, an agent would start without the user asking for it.
  @Test
  fun resumingIsRefusedOutsideTheUsersClickOrKey() {
    assertNull(resume("""{"app":"claude-code","session":"$session","directory":"/Users/me"}""", byUser = false))
  }

  // The session id is typed into the shell, so anything but an id's shape could run as a command.
  @Test
  fun resumingNeedsAKnownAgentASessionIdAndAnAbsoluteFolder() {
    assertNull(resume("""{"app":"aider","session":"$session","directory":"/Users/me"}"""))
    assertNull(resume("""{"app":"claude-code","session":"$session; rm -rf ~","directory":"/Users/me"}"""))
    assertNull(resume("""{"app":"claude-code","directory":"/Users/me"}"""))
    assertNull(resume("""{"app":"claude-code","session":"$session","directory":"src/nikol"}"""))
    assertNull(resume("""{"app":"claude-code","session":"$session"}"""))
    assertNull(resume("""{"app":"claude-code","session":"$session","directory":"/Users/me","workspace":"x"}"""))
  }

  @Test
  fun aResumedAgentsTitleIsOneVisibleLine() {
    val command = assertIs<Command.ResumeAgent>(resume("""{"app":"claude-code","session":"$session","directory":"/Users/me","title":"Fix‮\nthe build"}"""))
    assertEquals("Fix the build", command.agent.title)
    val long = assertIs<Command.ResumeAgent>(resume("""{"app":"claude-code","session":"$session","directory":"/Users/me","title":"${"a".repeat(10_000)}"}"""))
    assertEquals(AGENT_TITLE_LIMIT, long.agent.title?.length)
  }

  // A worker's session resumed in an ordinary tab would run with the user's own defaults.
  @Test
  fun aSessionOpenInATabIsNotResumedAgain() {
    val command = assertIs<Command.ResumeAgent>(resume("""{"app":"claude-code","session":"$session","directory":"/Users/me"}"""))
    assertEquals("Could not resume the session: it is open in a tab", resumeRefusal(command, modState(state) { _, _ -> session }) { true })
    assertNull(resumeRefusal(command, modState(state)) { true })
    assertNull(resumeRefusal(command, null) { true })
  }

  // A shell given a folder that is not there starts in the home folder, where the agent would not find the session.
  @Test
  fun aFolderThatIsGoneIsNotResumedAndTheNoticeShowsItCleaned() {
    val command = assertIs<Command.ResumeAgent>(resume("""{"app":"claude-code","session":"$session","directory":"/Users/me/src/gone\u202e"}"""))
    assertEquals("Could not resume the session: /Users/me/src/gone is gone", resumeRefusal(command, modState(state)) { false })
  }

  @Test
  fun anyOtherCommandIsRefused() {
    assertNull(modCommand("terminal.paste.confirm", "{}"))
    assertNull(modCommand("app.quit", "{}"))
    assertNull(modCommand("tab.close.confirm", "{}"))
    assertNull(modCommand("terminal.paste", "{}"))
    assertNull(modCommand("tab.select", """{"id":"x"}"""))
    assertNull(modCommand("tab.select", "not json"))
  }

  @Test
  fun listsTheShortcutsWithTheKeysTheUserSet() {
    val keys = keyMap(
      listOf(KeyBinding("cmd+k", "app.shortcuts.toggle"), KeyBinding(null, "tab.create"), KeyBinding("cmd+shift+c", "mod.popup.toggle", JsonObject(mapOf("id" to JsonPrimitive("containers"))))),
      listOf(PopupMod("containers", "Containers")),
    )
    val listed = modState(state, keys).keys
    assertEquals(ModKey("app.shortcuts.toggle", "Show shortcuts", "⌘K"), listed.single { it.command == "app.shortcuts.toggle" })
    assertEquals(ModKey("tab.create", "New tab", null), listed.single { it.command == "tab.create" })
    assertEquals(ModKey("mod.popup.toggle", "Open Containers", "⇧⌘C", id = "containers"), listed.single { it.command == "mod.popup.toggle" })
  }
}
