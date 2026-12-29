package io.github.mataku.nikol.app.lens

import io.github.mataku.nikol.lens.runtime.LensProject
import io.github.mataku.nikol.app.state.WorkspaceProject
import io.github.mataku.nikol.app.project.ProjectId
import io.github.mataku.nikol.app.project.Project
import io.github.mataku.nikol.settings.core.input.PopupLens
import io.github.mataku.nikol.app.input.keyMap
import io.github.mataku.nikol.lens.runtime.LensKey
import io.github.mataku.nikol.lens.runtime.LensRun
import io.github.mataku.nikol.lens.runtime.LensState
import io.github.mataku.nikol.settings.core.KeyBinding
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SidebarLayout
import io.github.mataku.nikol.settings.core.SidebarSettings
import io.github.mataku.nikol.settings.core.WorkspaceOrder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import io.github.mataku.nikol.lens.runtime.LensTab
import io.github.mataku.nikol.lens.runtime.LensWorkspace

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.app.delegation.AgentRun
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.app.git.PanePlace
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Axis
import io.github.mataku.nikol.app.state.Split
import io.github.mataku.nikol.app.state.SplitNode
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.app.persist.AGENT_TITLE_LIMIT
import io.github.mataku.nikol.app.persist.SavedAgent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.assertNull

class AppLensStateTest {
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
      LensState(
        workspaces = listOf(
          LensWorkspace(
            1,
            "nikol",
            active = true,
            tabs = listOf(
              LensTab(1, "fish", "/Users/me/nikol", active = false, agents = emptyList(), session = null, group = 1, shown = false),
              LensTab(2, "vim", "/Users/me/dotfiles", active = true, agents = emptyList(), session = null, group = 2, shown = true),
            ),
          ),
        ),
        focused = true,
      ),
      lensState(state).copy(keys = emptyList()),
    )
  }

  @Test
  fun panesOfASplitTabShareTheirGroupAndAreAllShown() {
    val root = SplitNode.Branch(Axis.HORIZONTAL, 0.5f, SplitNode.Leaf(TabId(2)), SplitNode.Leaf(TabId(1)))
    val split = state.copy(workspaces = state.workspaces.map { it.copy(splits = listOf(Split(root, TabId(2)))) })
    val tabs = lensState(split).workspaces.single().tabs
    assertEquals(listOf(2, 2), tabs.map { it.group })
    assertEquals(listOf(true, true), tabs.map { it.shown })
    assertEquals(listOf(false, true), tabs.map { it.active })
  }

  @Test
  fun eachTabCarriesThePlaceAndBranchItsHeaderShows() {
    val placed = state.copy(terminals = state.terminals + (TerminalId(1) to TerminalInfo(place = PanePlace("nikol", "feature/\u200Bx"))))
    val tab = lensState(placed).workspaces.single().tabs.first()
    assertEquals("nikol" to "feature/x", tab.place to tab.branch)
  }

  // Claude Code turns a spinner in front of its topic; the agent's name, which the title feeds, must not change with it.
  @Test
  fun aTurningSpinnerInTheTitleLeavesTheStateEqual() {
    val working = AgentRecords().report(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""), 1)
    fun titled(title: String) = state.copy(
      terminals = state.terminals + (TerminalId(1) to state.terminals.getValue(TerminalId(1)).copy(title = title, agent = working, foregroundIsShell = false)),
    )
    val states = listOf("⠋ fixing the build", "⠙ fixing the build", "✳ fixing the build").map { lensState(titled(it)) }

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

    val agent = lensState(agented).workspaces.single().tabs.first().agents.single()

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

    val tabs = lensState(withWorker).workspaces.single().tabs

    assertEquals(listOf(null, null, 1), tabs.map { it.startedBy })
    assertEquals(listOf(1, 0, 0), tabs.map { it.idleWorkers })
    assertEquals("codex", tabs.last().app)
  }

  @Test
  fun aWorkerCarriesItsRunAndOtherTabsNone() {
    val worker = Tab(TabId(3), TerminalId(3))
    val run = AgentRun(
      RunId(7), "codex", TabId(3), TerminalId(3), "/runs/7-1", reportsStatus = true, phaseSince = 0, workspace = WorkspaceId(1), caller = TabId(1),
      role = "review", task = "Review the diff.", startedAt = 1_765_000_000_000L,
    )
    val withWorker = state.copy(
      terminals = state.terminals + (TerminalId(3) to TerminalInfo(directory = "/Users/me/nikol")),
      workspaces = state.workspaces.map { it.copy(tabs = it.tabs + worker) },
      runs = mapOf(run.id to run, RunId(8) to run.copy(id = RunId(8), tab = TabId(9), terminal = TerminalId(9))),
    )

    val tabs = lensState(withWorker).workspaces.single().tabs

    assertEquals(listOf(null, null, LensRun(7, "review", "Review the diff.", "/runs/7-1/result.md", 1_765_000_000_000L)), tabs.map { it.run })
  }

  @Test
  fun aRunWithoutARoleOrBroughtBackAfterARestartSaysSoWithNull() {
    val worker = Tab(TabId(3), TerminalId(3))
    val run = AgentRun(RunId(7), "codex", TabId(3), TerminalId(3), "/runs/7-1", reportsStatus = true, phaseSince = 0, workspace = WorkspaceId(1), caller = TabId(1), restored = true)
    val withWorker = state.copy(
      terminals = state.terminals + (TerminalId(3) to TerminalInfo(directory = "/Users/me/nikol")),
      workspaces = state.workspaces.map { it.copy(tabs = it.tabs + worker) },
      runs = mapOf(run.id to run),
    )

    assertEquals(LensRun(7, null, null, "/runs/7-1/result.md", null), lensState(withWorker).workspaces.single().tabs.last().run)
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

    assertTrue(lensState(showing).workspaces.single().tabs.single { it.id == 3 }.shown)
  }

  // A sidebar lens's manifest may ask for its layout, which then wins over the settings.
  @Test
  fun theSidebarLayoutIsTheSettingsUnlessTheSidebarLensAsksForAnother() {
    assertEquals("nested", lensState(state).sidebar.layout)
    assertEquals("split", lensState(state.copy(settings = Settings(sidebar = SidebarSettings(SidebarLayout.SPLIT)))).sidebar.layout)
    assertEquals("split", lensState(state, sidebarLayout = "split").sidebar.layout)
  }

  @Test
  fun givesTheWorkspacesInTheOrderShownAndSaysWhichOrderItIs() {
    val second = Workspace(WorkspaceId(2), listOf(Tab(TabId(3), TerminalId(3))), TabId(3), updateRank = 1)
    val two = state.copy(workspaces = state.workspaces + second)
    val manual = lensState(two)
    assertEquals("manual", manual.workspaceOrder)
    assertEquals(listOf(1, 2), manual.workspaces.map { it.id })
    val recent = lensState(two.copy(settings = Settings(workspaceOrder = WorkspaceOrder.RECENT)))
    assertEquals("recent", recent.workspaceOrder)
    assertEquals(listOf(2, 1), recent.workspaces.map { it.id })
    assertEquals("Workspace 2", recent.workspaces.first().name)
  }

  @Test
  fun givesTheTabsInTheTabBarsOrderWithTheirRanksInEitherOrder() {
    val ranked = state.copy(workspaces = state.workspaces.map { it.copy(tabs = it.tabs.mapIndexed { index, tab -> tab.copy(updateRank = index + 1) }) })
    for (order in WorkspaceOrder.entries) {
      val tabs = lensState(ranked.copy(settings = Settings(workspaceOrder = order))).workspaces.single().tabs
      assertEquals(listOf(1 to 1, 2 to 2), tabs.map { it.id to it.updateRank }, "$order")
    }
  }

  @Test
  fun carriesTheSessionIdOfTheAgentInATab() {
    val id = "7a9412ae-d34d-4fa9-9053-1dcc88c96070"
    val tabs = lensState(state) { terminal, _ -> if (terminal == TerminalId(2)) id else null }.workspaces.single().tabs
    assertEquals(listOf(null, id), tabs.map { it.session })
  }

  // A lens builds file paths from the id, so anything else, such as "../x", never reaches it.
  @Test
  fun leavesOutASessionIdOfAnotherShape() {
    val tabs = lensState(state) { _, _ -> "../secret" }.workspaces.single().tabs
    assertEquals(listOf(null, null), tabs.map { it.session })
  }

  @Test
  fun aLensMaySelectAWorkspaceOrATab() {
    assertEquals(Command.SelectWorkspace(WorkspaceId(2)), lensCommand("workspace.select", """{"id":2}"""))
    assertEquals(Command.SelectTab(TabId(5)), lensCommand("tab.select", """{"id":5}"""))
    assertEquals(Command.ClosePopup, lensCommand("lens.popup.close", "{}"))
  }

  // The runtime lets the folder through only for a lens whose manifest allows it; here it must still be the user's key or click and a path Nikol can open.
  // Only the user's key or the shortcut list starts an action: a lens that could would run any program through one.
  @Test
  fun aLensCannotStartAnActionNorShowItsQuestion() {
    for (name in listOf("action.run", "action.question.show", "action.question.hide")) {
      assertNull(lensCommand(name, """{"id":"new-branch","run":1}"""), name)
      assertNull(lensCommand(name, """{"id":"new-branch","run":1}""", byUser = true, lens = "Lens"), name)
    }
  }

  @Test
  fun aLensAnsweringTheUserOpensATabOrAWorkspaceInAFolder() {
    assertEquals(Command.CreateTab(directory = "/Users/me/src/nikol"), lensCommand("tab.create", """{"directory":"/Users/me/src/nikol"}""", byUser = true))
    assertEquals(Command.CreateWorkspace(directory = "/Users/me/src/nikol"), lensCommand("workspace.create", """{"directory":"/Users/me/src/nikol"}""", byUser = true))
    assertNull(lensCommand("tab.create", """{"directory":"/Users/me/src/nikol"}"""))
    assertNull(lensCommand("workspace.create", """{"directory":"/Users/me/src/nikol"}"""))
    for (folder in listOf("\"src/nikol\"", "\"~/src\"", "\"\"", "null", "7", "[\"/tmp\"]", "\"/a\\u0000b\"", "\"/${"a".repeat(1024)}\"")) {
      assertNull(lensCommand("tab.create", """{"directory":$folder}""", byUser = true), folder)
      assertNull(lensCommand("workspace.create", """{"directory":$folder}""", byUser = true), folder)
    }
  }

  @Test
  fun aFolderThatIsGoneOpensNothingAndTheNoticeShowsItCleaned() {
    val gone = "/Users/me/go\u202Ene"
    assertEquals("Could not open a tab: /Users/me/gone is gone", openRefusal(Command.CreateTab(directory = gone)) { false })
    assertEquals("Could not open a workspace: /Users/me/gone is gone", openRefusal(Command.CreateWorkspace(directory = gone)) { false })
    assertNull(openRefusal(Command.CreateTab(directory = gone)) { true })
    assertNull(openRefusal(Command.CreateTab()) { false })
    assertNull(openRefusal(Command.CreateWorkspace()) { false })
    assertNull(openRefusal(Command.NextWorkspace) { false })
  }

  @Test
  fun aLookAtAFolderThatTookTooLongDropsWhatItWasFor() {
    val open = Command.CreateTab(directory = "/Volumes/x/repo")
    fun after(command: Command, tookMillis: Long, there: Boolean): Command? {
      var now = 5_000_000_000L
      return afterFolderLook(command, "Repos", null, { now += tookMillis * 1_000_000; there }, { now })
    }
    assertEquals(open, after(open, 10, there = true))
    assertEquals(Command.ShowLensNotice("Repos", "Could not open a tab: /Volumes/x/repo is gone"), after(open, 10, there = false))
    assertNull(after(open, FOLDER_LOOK_MILLIS + 1, there = true))
    assertNull(after(open, FOLDER_LOOK_MILLIS + 1, there = false))
    assertEquals(Command.CreateTab(), after(Command.CreateTab(), 0, there = false))
    assertEquals(Command.NextWorkspace, after(Command.NextWorkspace, 0, there = false))
  }

  @Test
  fun aLensMayRunWhatTheUserRunsByKeyWithoutLosingWork() {
    assertEquals(Command.ToggleShortcuts, lensCommand("app.shortcuts.toggle", "{}"))
    assertEquals(Command.OpenSettings(), lensCommand("app.settings.open", "{}"))
    assertEquals(Command.CreateTab(), lensCommand("tab.create", "{}"))
    assertEquals(Command.CreateWorkspace(byUser = false), lensCommand("workspace.create", "{}"))
    assertEquals(Command.CreateWorkspace(), lensCommand("workspace.create", "{}", byUser = true))
    assertEquals(Command.NextWorkspace, lensCommand("workspace.next", "{}"))
    assertEquals(Command.PreviousWorkspace, lensCommand("workspace.previous", "{}"))
    assertEquals(Command.TogglePopup("containers"), lensCommand("lens.popup.toggle", """{"id":"containers"}"""))
    assertNull(lensCommand("lens.popup.toggle", "{}"))
  }

  @Test
  fun aLensMayPutTextOnTheClipboard() {
    assertEquals(Command.WriteClipboard("https://github.com/o/r/pull/1"), lensCommand("clipboard.write", """{"text":"https://github.com/o/r/pull/1"}"""))
    assertNull(lensCommand("clipboard.write", """{"text":3}"""))
    assertNull(lensCommand("clipboard.write", "{}"))
  }

  @Test
  fun aLensAnsweringTheUserMayCloseOrRenameWhatItShows() {
    assertEquals(Command.CloseWorkspace(WorkspaceId(2)), lensCommand("workspace.close", """{"id":2}""", byUser = true))
    assertEquals(Command.CloseTab(TabId(5)), lensCommand("tab.close", """{"id":5}""", byUser = true))
    assertEquals(Command.RenameWorkspace(WorkspaceId(2), "api"), lensCommand("workspace.rename", """{"id":2,"name":"api"}""", byUser = true))
    assertEquals(Command.CloseIdleWorkers(TabId(5)), lensCommand("agent.run.closeIdle", """{"id":5}""", byUser = true))
    assertEquals(Command.SetWorkspaceOrder(WorkspaceOrder.RECENT), lensCommand("settings.workspaceOrder.set", """{"order":"recent"}""", byUser = true))
    assertEquals(Command.SetWorkspaceOrder(WorkspaceOrder.MANUAL), lensCommand("settings.workspaceOrder.set", """{"order":"manual"}""", byUser = true))
    assertNull(lensCommand("settings.workspaceOrder.set", """{"order":"recent"}"""))
  }

  // A timer or a state change is no act of the user's, and closing a workspace stops its programs without asking.
  @Test
  fun closingOrRenamingIsRefusedOutsideTheUsersClickOrKey() {
    assertNull(lensCommand("workspace.close", """{"id":2}"""))
    assertNull(lensCommand("tab.close", """{"id":5}"""))
    assertNull(lensCommand("workspace.rename", """{"id":2,"name":"api"}"""))
    assertNull(lensCommand("agent.run.closeIdle", """{"id":5}"""))
  }

  @Test
  fun closingOrRenamingNeedsWhatToActOn() {
    assertNull(lensCommand("tab.close", "{}", byUser = true))
    assertNull(lensCommand("settings.workspaceOrder.set", """{"order":"newest"}""", byUser = true))
    assertNull(lensCommand("settings.workspaceOrder.set", """{"order":1}""", byUser = true))
    assertNull(lensCommand("settings.workspaceOrder.set", "{}", byUser = true))
    assertNull(lensCommand("workspace.close", """{"id":"x"}""", byUser = true))
    assertNull(lensCommand("workspace.rename", """{"id":2}""", byUser = true))
    assertNull(lensCommand("workspace.rename", """{"id":2,"name":3}""", byUser = true))
  }

  @Test
  fun aLensAnsweringTheUserMayMoveAWorkspaceOrATab() {
    assertEquals(Command.MoveWorkspace(WorkspaceId(2), WorkspaceId(1)), lensCommand("workspace.move", """{"id":2,"before":1}""", byUser = true))
    assertEquals(Command.MoveWorkspace(WorkspaceId(2), null), lensCommand("workspace.move", """{"id":2,"before":null}""", byUser = true))
    assertEquals(Command.MoveWorkspace(WorkspaceId(2), null), lensCommand("workspace.move", """{"id":2}""", byUser = true))
    assertEquals(Command.MoveTab(TabId(5), TabId(3)), lensCommand("tab.move", """{"id":5,"before":3}""", byUser = true))
  }

  // A lens reordering on a timer would move the workspaces under the user's pointer.
  @Test
  fun movingIsRefusedOutsideTheUsersActOrWithoutWhatToMove() {
    assertNull(lensCommand("workspace.move", """{"id":2,"before":1}"""))
    assertNull(lensCommand("tab.move", """{"id":5,"before":3}"""))
    assertNull(lensCommand("workspace.move", """{"before":1}""", byUser = true))
    assertNull(lensCommand("workspace.move", """{"id":2,"before":"1"}""", byUser = true))
  }

  private val session = "3ebfc2a0-dbc3-4249-8cba-0368c2577591"

  private fun resume(args: String, byUser: Boolean = true) = lensCommand("agent.resume", args, byUser, lens = "History")

  @Test
  fun aLensAnsweringTheUserMayResumeAnAgentsSession() {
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
    assertEquals("Could not resume the session: it is open in a tab", resumeRefusal(command, lensState(state) { _, _ -> session }) { true })
    assertNull(resumeRefusal(command, lensState(state)) { true })
    assertNull(resumeRefusal(command, null) { true })
  }

  // A shell given a folder that is not there starts in the home folder, where the agent would not find the session.
  @Test
  fun aFolderThatIsGoneIsNotResumedAndTheNoticeShowsItCleaned() {
    val command = assertIs<Command.ResumeAgent>(resume("""{"app":"claude-code","session":"$session","directory":"/Users/me/src/gone\u202e"}"""))
    assertEquals("Could not resume the session: /Users/me/src/gone is gone", resumeRefusal(command, lensState(state)) { false })
  }

  @Test
  fun anyOtherCommandIsRefused() {
    assertNull(lensCommand("terminal.paste.confirm", "{}"))
    assertNull(lensCommand("app.quit", "{}"))
    assertNull(lensCommand("tab.close.confirm", "{}"))
    assertNull(lensCommand("terminal.paste", "{}"))
    assertNull(lensCommand("terminal.dropFiles", """{"id":1,"paths":["/a"]}""", byUser = true))
    assertNull(lensCommand("tab.select", """{"id":"x"}"""))
    assertNull(lensCommand("tab.select", "not json"))
  }

  @Test
  fun listsTheShortcutsWithTheKeysTheUserSet() {
    val keys = keyMap(
      listOf(KeyBinding("cmd+k", "app.shortcuts.toggle"), KeyBinding(null, "tab.create"), KeyBinding("cmd+shift+c", "lens.popup.toggle", JsonObject(mapOf("id" to JsonPrimitive("containers"))))),
      listOf(PopupLens("containers", "Containers")),
    )
    val listed = lensState(state, keys).keys
    assertEquals(LensKey("app.shortcuts.toggle", "Show shortcuts", "⌘K"), listed.single { it.command == "app.shortcuts.toggle" })
    assertEquals(LensKey("tab.create", "New tab", null), listed.single { it.command == "tab.create" })
    assertEquals(LensKey("lens.popup.toggle", "Open Containers", "⇧⌘C", id = "containers"), listed.single { it.command == "lens.popup.toggle" })
  }

  private val ruby = Project(ProjectId("a".repeat(32)), "Ruby 4.1", "Upgrade", "Keep it secret", listOf("/src/app"))

  @Test
  fun aLensSeesTheProjectsAndWhichWorkspaceIsWhose() {
    val auth = ruby.copy(id = ProjectId("b".repeat(32)), title = "Auth", done = true)
    val workspace = Workspace(WorkspaceId(7), listOf(Tab(TabId(7), TerminalId(7))), TabId(7), project = WorkspaceProject(ruby.id, TabId(7)))
    val lens = lensState(AppState(workspaces = listOf(workspace), projects = listOf(auth, ruby)))
    assertEquals(listOf(LensProject(auth.id.value, "Auth", "Upgrade", true, null), LensProject(ruby.id.value, "Ruby 4.1", "Upgrade", false, 7)), lens.projects)
    assertEquals(ruby.id.value, lens.workspaces.single().project)
    assertTrue("secret" !in lens.toString() && "/src/app" !in lens.toString())
    assertEquals(listOf("projects", "workspaces"), lens.sidebar.sections)
    assertEquals(listOf("workspaces", "projects"), lensState(AppState(projectsBelow = true)).sidebar.sections)
  }

  // Opening a project starts an agent, so a timer must not.
  @Test
  fun aLensRunsProjectCommandsOnlyForTheUser() {
    val id = ruby.id.value
    val commands = listOf(
      Triple("project.open", """{"id":"$id"}""", Command.OpenProject(ruby.id)),
      Triple("project.form.open", """{"id":"$id"}""", Command.OpenProjectForm(ruby.id)),
      Triple("project.form.open", "{}", Command.OpenProjectForm()),
      Triple("project.done.set", """{"id":"$id","done":true}""", Command.SetProjectDone(ruby.id, true)),
      Triple("sidebar.section.move", """{"id":"projects","before":null}""", Command.SetProjectsBelow(true)),
      Triple("sidebar.section.move", """{"id":"workspaces","before":null}""", Command.SetProjectsBelow(false)),
      Triple("sidebar.section.move", """{"id":"workspaces","before":"projects"}""", Command.SetProjectsBelow(true)),
      Triple("sidebar.section.move", """{"id":"projects","before":"workspaces"}""", Command.SetProjectsBelow(false)),
    )
    for ((name, args, command) in commands) {
      assertEquals(command, lensCommand(name, args, byUser = true), "$name $args")
      assertNull(lensCommand(name, args), name)
    }
  }

  @Test
  fun aProjectCommandWithWrongArgumentsDoesNothing() {
    listOf("project.open" to "{}", "project.open" to """{"id":"../x"}""", "project.form.open" to """{"id":3}""", "project.done.set" to """{"id":"${ruby.id.value}"}""", "sidebar.section.move" to """{"id":"agents","before":null}""", "sidebar.section.move" to """{"id":"projects","before":"projects"}""")
      .forEach { (name, args) -> assertNull(lensCommand(name, args, byUser = true), "$name $args") }
  }
}
