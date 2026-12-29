package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.persist.AgentApp
import io.github.mataku.nikol.app.persist.AgentSession
import io.github.mataku.nikol.app.persist.AgentSessions
import io.github.mataku.nikol.app.persist.SavedAgent
import io.github.mataku.nikol.app.persist.SavedLayout
import io.github.mataku.nikol.app.persist.SavedTab
import io.github.mataku.nikol.app.persist.SavedWorkspace
import io.github.mataku.nikol.settings.core.LoadedSettings
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.terminal.runtime.process.Foreground
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppStoreLayoutTest {
  private val session = "7a9412ae-d34d-4fa9-9053-1dcc88c96070"
  private val host = FakeHost()
  private val saver = FakeLayoutSaver()
  private val posted = ArrayList<() -> Unit>()
  private val sessions = AgentSessions { app, group ->
    if (app == AgentApp.CLAUDE_CODE && group == 200) AgentSession("/Users/me/nikol", session) else null
  }
  private val savedSettings = ArrayList<Settings>()
  private var wallTime = 0L
  private var store = store(Settings())
  private val state get() = store.state.value

  private fun store(settings: Settings) =
    AppStore(host, FakeClipboard(), LoadedSettings(settings, SettingsLoad.OK), { savedSettings += it }, saver, sessions, "mamac", wallClock = { wallTime }) { posted += it }

  private fun send(id: TerminalId, event: TerminalEvent) {
    host.listeners.getValue(id)(event)
    posted.toList().also { posted.clear() }.forEach { it() }
  }

  private val layout = SavedLayout(
    activeWorkspace = 1,
    workspaces = listOf(
      SavedWorkspace(0, listOf(SavedTab("/Users/me"))),
      SavedWorkspace(
        1,
        listOf(
          SavedTab("/Users/me/dotfiles"),
          SavedTab("/Users/me/nikol", SavedAgent("claude-code", session)),
          SavedTab(null, SavedAgent("codex")),
        ),
      ),
    ),
  )

  private fun restore(layout: SavedLayout = this.layout, size: GridSize? = GridSize(100, 30)) = store.run(Command.RestoreWorkspaces(layout, size))

  @Test
  fun restoreBuildsTheWorkspacesAndTabsInOrder() {
    restore()
    assertEquals(listOf(1, 3), state.workspaces.map { it.tabs.size })
    val terminals = state.workspaces.flatMap { it.tabs }.map { it.terminal }
    assertEquals(listOf("/Users/me", "/Users/me/dotfiles", "/Users/me/nikol", null), terminals.map { host.directories[it] })
    assertTrue(host.created.values.all { it == GridSize(100, 30) })
  }

  @Test
  fun restoreBringsBackTheActiveWorkspaceAndTab() {
    restore()
    assertEquals(state.workspaces[1].id, state.activeWorkspace)
    assertEquals(state.workspaces[1].tabs[1].id, state.workspaces[1].activeTab)
  }

  @Test
  fun restoreBringsBackWorkspaceNames() {
    restore(layout.copy(workspaces = listOf(layout.workspaces[0].copy(name = "home"), layout.workspaces[1])))
    assertEquals(listOf("home", null), state.workspaces.map { it.name })
  }

  @Test
  fun aRenameIsSavedAndIsAChange() {
    restore()
    val before = saver.changes
    store.run(Command.RenameWorkspace(state.workspaces[0].id, "home"))
    assertTrue(saver.changes > before)
    assertEquals(listOf("home", null), store.snapshot()!!.workspaces.map { it.name })
  }

  @Test
  fun restoreTypesTheResumeCommandOnlyIntoAgentTabs() {
    restore()
    val terminals = state.workspaces.flatMap { it.tabs }.map { it.terminal }
    assertEquals(listOf(null, null, "claude --resume $session\r", "codex resume\r"), terminals.map { host.inputs[it] })
  }

  @Test
  fun aResumedAgentShowsItsSavedTitleUntilItNamesItselfAgain() {
    restore(layout.copy(workspaces = listOf(SavedWorkspace(0, listOf(SavedTab("/Users/me/nikol", SavedAgent("claude-code", session, title = "Fix the login bug")))))))
    val agent = state.workspaces.single().tabs.single().terminal
    host.probes[agent] = TerminalProbe("/Users/me/nikol", Foreground(200, "claude", isShell = false))
    send(agent, TerminalEvent.ForegroundChanged("claude", isShell = false))
    send(agent, TerminalEvent.StatusReported(ProgramStatus(ProgramStatus.State.IDLE, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "")))
    send(agent, TerminalEvent.TitleChanged("✳ Claude Code"))
    fun name() = state.agentGroups.single().agents.single().row.name
    assertEquals("Fix the login bug", name())
    assertEquals("Fix the login bug", store.snapshot()!!.workspaces.single().tabs.single().agent?.title)
    send(agent, TerminalEvent.TitleChanged("⠂ Add a scrollbar"))
    assertEquals("Add a scrollbar", name())
    assertEquals("Add a scrollbar", store.snapshot()!!.workspaces.single().tabs.single().agent?.title)
  }

  private fun reportFromRestoredClaude(state: ProgramStatus.State): Long? {
    val stopped = layout.copy(workspaces = listOf(SavedWorkspace(0, listOf(SavedTab("/Users/me/nikol", SavedAgent("claude-code", session, since = 1_000))))))
    restore(stopped)
    val agent = this.state.workspaces.single().tabs.single().terminal
    host.probes[agent] = TerminalProbe("/Users/me/nikol", Foreground(200, "claude", isShell = false))
    wallTime = 9_000
    send(agent, TerminalEvent.StatusReported(ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "")))
    return this.state.terminals.getValue(agent).agent.agents.single().stateSince
  }

  @Test
  fun anAgentThatStopsIsSavedButOneThatReportsTheSameStateAgainIsNot() {
    restore()
    val agent = state.workspaces[1].tabs[1].terminal
    host.probes[agent] = TerminalProbe("/Users/me/nikol", Foreground(200, "claude", isShell = false))
    fun report(reported: ProgramStatus.State) = send(agent, TerminalEvent.StatusReported(ProgramStatus(reported, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "")))
    report(ProgramStatus.State.WORKING)
    val working = saver.changes
    wallTime = 5_000
    report(ProgramStatus.State.DONE)
    val stopped = saver.changes
    wallTime = 9_000
    report(ProgramStatus.State.DONE)
    assertEquals(listOf(working + 1, stopped), listOf(stopped, saver.changes))
  }

  @Test
  fun aResumedAgentThatIsStillStoppedKeepsTheTimeItStopped() {
    assertEquals(1_000, reportFromRestoredClaude(ProgramStatus.State.IDLE))
  }

  @Test
  fun aResumedAgentThatStartsWorkingCountsFromNow() {
    assertEquals(9_000, reportFromRestoredClaude(ProgramStatus.State.WORKING))
  }

  @Test
  fun aNewSidebarWidthIsSaved() {
    restore()
    val before = saver.changes
    store.run(Command.SetSidebarWidth(320))
    assertTrue(saver.changes > before)
    assertEquals(320, store.snapshot()!!.sidebarWidth)
  }

  @Test
  fun rightPaneWidthsAreNotSaved() {
    restore()
    val before = saver.changes
    store.run(Command.SetPanelLensWidth(320))
    store.run(Command.SetSideLensWidth("inbox", 400))
    assertEquals(before, saver.changes)
  }

  @Test
  fun restoreBringsBackTheSidebarWidth() {
    restore(layout.copy(sidebarWidth = 320))
    assertEquals(320, state.sidebarWidth)
  }

  @Test
  fun restoringNoWorkspacesStillBringsBackTheSidebarWidth() {
    restore(SavedLayout(sidebarWidth = 320))
    assertEquals(320, state.sidebarWidth)
  }

  @Test
  fun aSavedSidebarWidthOutsideTheLimitsIsBroughtWithinThem() {
    restore(layout.copy(sidebarWidth = 5))
    assertEquals(180, state.sidebarWidth)
  }

  @Test
  fun restoringNothingOpensOneWorkspace() {
    restore(SavedLayout())
    assertEquals(1, state.workspaces.size)
    assertNull(host.inputs.values.single())
  }

  @Test
  fun changesAreReportedOnlyAfterTheFirstWorkspaceExists() {
    store.run(Command.SetFontSize(15))
    assertEquals(0, saver.changes)
    restore()
    assertTrue(saver.changes > 0)
  }

  @Test
  fun aNewTabIsAChange() {
    restore()
    val before = saver.changes
    store.run(Command.CreateTab())
    assertTrue(saver.changes > before)
  }

  @Test
  fun aTitleIsNotAChange() {
    restore()
    val before = saver.changes
    send(state.active!!, TerminalEvent.TitleChanged("vim"))
    assertEquals(before, saver.changes)
  }

  @Test
  fun snapshotDescribesEachTabFromTheHost() {
    restore()
    val agent = state.workspaces[1].tabs[1].terminal
    send(agent, TerminalEvent.StatusReported(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "")))
    host.probes[agent] = TerminalProbe("/Users/me/nikol", Foreground(200, "claude", isShell = false))
    host.probes[state.workspaces[0].tabs[0].terminal] = TerminalProbe("/Users/me/src", Foreground(100, "fish", isShell = true))
    assertEquals(
      SavedLayout(
        activeWorkspace = 1,
        workspaces = listOf(
          SavedWorkspace(0, listOf(SavedTab("/Users/me/src"))),
          SavedWorkspace(
            1,
            listOf(SavedTab(null), SavedTab("/Users/me/nikol", SavedAgent("claude-code", session)), SavedTab(null, SavedAgent("codex"))),
          ),
        ),
      ),
      store.snapshot(),
    )
  }

  @Test
  fun agentsRestoredButNotYetReportingAreSavedAgain() {
    restore()
    val agents = state.workspaces[1].tabs.drop(1).map { it.terminal }
    agents.forEach { host.probes[it] = TerminalProbe("/Users/me/nikol", Foreground(100, "fish", isShell = true)) }
    assertEquals(
      listOf(SavedAgent("claude-code", session), SavedAgent("codex")),
      store.snapshot()!!.workspaces[1].tabs.drop(1).map { it.agent },
    )
  }

  @Test
  fun aRestoredAgentIsForgottenOnceTheTabReports() {
    restore()
    val codex = state.workspaces[1].tabs[2].terminal
    send(codex, TerminalEvent.StatusReported(ProgramStatus(ProgramStatus.State.IDLE, ProgramStatus.Kind.NONE, null, "", "codex", "", "")))
    send(codex, TerminalEvent.StatusReported(ProgramStatus(ProgramStatus.State.CLEAR, ProgramStatus.Kind.NONE, null, "", "", "", "")))
    host.probes[codex] = TerminalProbe("/Users/me", Foreground(100, "fish", isShell = true))
    assertEquals(SavedTab("/Users/me"), store.snapshot()!!.workspaces[1].tabs[2])
  }

  @Test
  fun snapshotIsNothingBeforeTheFirstWorkspace() {
    assertNull(store.snapshot())
  }

  @Test
  fun quitSavesBeforeClosingAnyTerminal() {
    restore()
    host.onClose = { assertEquals(1, saver.saved.size) }
    store.run(Command.Quit)
    assertEquals(4, saver.saved.single().workspaces.sumOf { it.tabs.size })
    assertEquals(4, host.closed.size)
  }

  @Test
  fun nothingIsSavedOnceQuitting() {
    restore()
    store.run(Command.Quit)
    val changes = saver.changes
    state.workspaces.flatMap { it.tabs }.map { it.terminal }.forEach { send(it, TerminalEvent.Exited(0)) }
    assertEquals(changes, saver.changes)
    assertEquals(1, saver.saved.size)
    assertNull(store.snapshot())
  }

  @Test
  fun closingTheLastTabSavesAnEmptyLayout() {
    store.run(Command.CreateWorkspace())
    store.run(Command.CloseTab())
    assertEquals(SavedLayout(), saver.saved.single())
  }

  @Test
  fun quitBeforeAnyWorkspaceSavesNothing() {
    store.run(Command.Quit)
    assertTrue(saver.saved.isEmpty())
  }

  @Test
  fun turningRestoreOffDiscardsTheLayoutAndStopsSaving() {
    restore()
    store.run(Command.SetRestoreWorkspaces(false))
    assertEquals(1, saver.discarded)
    assertEquals(false, savedSettings.last().restoreWorkspaces)
    val changes = saver.changes
    store.run(Command.CreateTab())
    assertEquals(changes, saver.changes)
    assertNull(store.snapshot())
    store.run(Command.Quit)
    assertTrue(saver.saved.isEmpty())
  }

  @Test
  fun turningRestoreOnSavesAgain() {
    store = store(Settings(restoreWorkspaces = false))
    store.run(Command.CreateWorkspace())
    val changes = saver.changes
    store.run(Command.SetRestoreWorkspaces(true))
    assertTrue(saver.changes > changes)
  }
}
