package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.agent.AgentMark
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.app.delegation.RunPhase
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppStoreRunTest {
  private val host = FakeHost()
  private val posted = ArrayList<() -> Unit>()
  private var now = 1_000L
  private var wallNow = 1_765_000_000_000L
  private val store = AppStore(host, FakeClipboard(), clock = { now }, wallClock = { wallNow }) { posted += it }
  private val state get() = store.state.value

  private fun send(id: TerminalId, event: TerminalEvent) {
    host.listeners.getValue(id)(event)
    posted.toList().also { posted.clear() }.forEach { it() }
  }

  private fun create(): TerminalId {
    store.run(Command.CreateWorkspace())
    return state.active!!
  }

  private fun start(caller: TerminalId, id: RunId = RunId(1)) =
    store.run(Command.StartRun(id, caller, "codex", reportsStatus = true, folder = "/runs/1-100", directory = "/src/app", script = "/start/1.sh"))

  private fun report(state: State, id: String = "") =
    TerminalEvent.StatusReported(ProgramStatus(state, ProgramStatus.Kind.NONE, null, id, "codex", "", ""))

  @Test
  fun startOpensATabRightAfterTheCallersWithoutShowingIt() {
    val caller = create()
    store.run(Command.CreateTab())
    val other = state.active!!
    store.run(Command.SelectTab(state.currentWorkspace!!.tabs.first().id))
    start(caller)
    val run = state.runs.getValue(RunId(1))
    val workspace = state.currentWorkspace!!
    assertEquals(listOf(caller, run.terminal, other), workspace.tabs.map { it.terminal })
    assertEquals(caller, workspace.activeTerminal)
    assertEquals(run.tab, workspace.tabs[1].id)
    assertEquals("/src/app", host.directories[run.terminal])
    assertEquals(" sh '/start/1.sh'\r", host.inputs[run.terminal])
    assertEquals(1_000L, run.phaseSince)
    assertEquals(RunPhase.STARTING, run.phase)
  }

  private fun finish(id: RunId, at: Long) {
    val worker = state.runs.getValue(id).terminal
    now = at
    send(worker, TerminalEvent.ForegroundChanged("codex", isShell = false))
    send(worker, report(State.DONE))
  }

  @Test
  fun aWorkerFinishingOverTheLimitClosesTheOneThatWorkedLongestAgo() {
    val caller = create()
    store.run(Command.SetIdleWorkerLimit(2))
    (1..3).forEach { start(caller, RunId(it)) }
    finish(RunId(2), at = 2_000)
    finish(RunId(1), at = 3_000)
    assertTrue(host.closed.isEmpty())
    finish(RunId(3), at = 4_000)
    assertEquals(listOf(state.runs.getValue(RunId(2)).terminal), host.closed)
    assertEquals(3, state.runs.size)
  }

  @Test
  fun loweringTheLimitClosesIdleWorkersAtOnceAndNoLimitKeepsThem() {
    val caller = create()
    store.run(Command.SetIdleWorkerLimit(null))
    (1..3).forEach { start(caller, RunId(it)) }
    (1..3).forEach { finish(RunId(it), at = 1_000L + it) }
    assertTrue(host.closed.isEmpty())
    store.run(Command.SetIdleWorkerLimit(1))
    assertEquals(listOf(RunId(1), RunId(2)).map { state.runs.getValue(it).terminal }.toSet(), host.closed.toSet())
  }

  @Test
  fun startFromATerminalThatIsGoneOpensNothing() {
    create()
    start(TerminalId(99))
    assertTrue(state.runs.isEmpty())
    assertEquals(1, state.workspaces.single().tabs.size)
  }

  @Test
  fun foregroundAndReportsOfTheWorkerMoveItsRun() {
    val caller = create()
    start(caller)
    val worker = state.runs.getValue(RunId(1)).terminal
    now = 2_000
    send(worker, TerminalEvent.ForegroundChanged("codex", isShell = false))
    now = 3_000
    send(worker, report(State.WORKING))
    send(worker, report(State.DONE, id = "main/helper"))
    val run = state.runs.getValue(RunId(1))
    assertEquals(2_000L, run.agentSince)
    assertEquals(RunPhase.WORKING, run.phase)
    assertEquals(State.WORKING, run.lastState)
    assertEquals(3_000L, run.lastReportAt)
  }

  @Test
  fun reportsOfOtherTerminalsLeaveTheRunAlone() {
    val caller = create()
    start(caller)
    val before = state.runs.getValue(RunId(1))
    send(caller, report(State.DONE))
    assertEquals(before, state.runs.getValue(RunId(1)))
  }

  @Test
  fun sendSubmitsTheTextToTheWorkerAndStartsAFreshPhase() {
    val caller = create()
    start(caller)
    val worker = state.runs.getValue(RunId(1)).terminal
    send(worker, TerminalEvent.ForegroundChanged("codex", isShell = false))
    send(worker, report(State.DONE))
    now = 9_000
    store.run(Command.SendToRun(RunId(1), "Fix the review comments.", agentInFront = true))
    assertEquals(listOf(worker to "Fix the review comments."), host.submitted)
    val run = state.runs.getValue(RunId(1))
    assertEquals(9_000L, run.phaseSince)
    assertNull(run.lastState)
  }

  @Test
  fun aRunKeepsItsRoleItsTaskAndWhenItStarted() {
    val caller = create()
    store.run(Command.StartRun(RunId(1), caller, "codex", reportsStatus = true, folder = "/runs/1-100", directory = "/src/app", script = "/start/1.sh", role = "review", task = "Review the diff."))
    val run = state.runs.getValue(RunId(1))
    assertEquals("review", run.role)
    assertEquals("Review the diff.", run.task)
    assertEquals(1_765_000_000_000L, run.startedAt)
  }

  // The command's sender cleans them too; the store does not rely on it, since what it keeps goes to every lens.
  @Test
  fun aRunsRoleAndTaskAreCleanedWhoeverSendsTheCommand() {
    val caller = create()
    store.run(Command.StartRun(RunId(1), caller, "codex", reportsStatus = true, folder = "/runs/1-100", directory = "/src/app", script = "/start/1.sh", role = "../x", task = "Fix\u202E it\nnow"))
    val run = state.runs.getValue(RunId(1))
    assertNull(run.role)
    assertEquals("Fix it", run.task)
  }

  @Test
  fun sendReplacesTheTaskAndWhenItStarted() {
    val caller = create()
    store.run(Command.StartRun(RunId(1), caller, "codex", reportsStatus = true, folder = "/runs/1-100", directory = "/src/app", script = "/start/1.sh", role = "review", task = "Review the diff."))
    send(state.runs.getValue(RunId(1)).terminal, TerminalEvent.ForegroundChanged("codex", isShell = false))
    wallNow += 60_000
    store.run(Command.SendToRun(RunId(1), "\nFix the review comments.\nThere are three.", agentInFront = true))
    val run = state.runs.getValue(RunId(1))
    assertEquals("review", run.role)
    assertEquals("Fix the review comments.", run.task)
    assertEquals(1_765_000_060_000L, run.startedAt)
  }

  @Test
  fun sendTypesNothingWhenTheSystemAlreadyHasTheShellBack() {
    val caller = create()
    start(caller)
    val worker = state.runs.getValue(RunId(1)).terminal
    send(worker, TerminalEvent.ForegroundChanged("codex", isShell = false))
    store.run(Command.SendToRun(RunId(1), "rm -rf ~", agentInFront = false))
    assertTrue(host.submitted.isEmpty())
  }

  @Test
  fun aRunBelongsToTheWorkspaceOfItsCaller() {
    val caller = create()
    start(caller)
    assertEquals(state.currentWorkspace!!.id, state.runs.getValue(RunId(1)).workspace)
  }

  @Test
  fun sendTypesNothingWhileTheShellHasTheForeground() {
    val caller = create()
    start(caller)
    store.run(Command.SendToRun(RunId(1), "rm -rf ~", agentInFront = true))
    assertTrue(host.submitted.isEmpty())
  }

  @Test
  fun aWorkerIsListedUnderTheAgentThatStartedIt() {
    val caller = create()
    send(caller, TerminalEvent.ForegroundChanged("codex", isShell = false))
    send(caller, report(State.WORKING))
    start(caller)
    val run = state.runs.getValue(RunId(1))
    assertEquals(tabOf(caller), run.caller)
    send(run.terminal, TerminalEvent.ForegroundChanged("codex", isShell = false))
    send(run.terminal, report(State.BLOCKED))
    val entry = state.agentGroups.single().agents.single()
    assertEquals(tabOf(caller), entry.tab)
    assertEquals(listOf(run.tab), entry.workers.map { it.tab })
    assertEquals(AgentMark.BLOCKED, entry.urgency)
  }

  @Test
  fun aWorkerThatHasNotReportedYetStillHasALine() {
    val caller = create()
    start(caller)
    val worker = state.agentGroups.single().agents.single().workers.single()
    assertEquals(state.runs.getValue(RunId(1)).tab, worker.tab)
    assertEquals("Codex", worker.row.name)
  }

  @Test
  fun closingTheCallersTabClosesItsWorkers() {
    val caller = create()
    store.run(Command.CreateTab())
    val other = state.active!!
    store.run(Command.SelectTab(tabOf(caller)))
    start(caller)
    start(caller, RunId(2))
    val workers = listOf(RunId(1), RunId(2)).map { state.runs.getValue(it).terminal }
    store.run(Command.CloseTab(tabOf(caller)))
    assertEquals(listOf(other), state.currentWorkspace!!.tabs.map { it.terminal })
    assertEquals(workers.toSet() + caller, host.closed.toSet())
    assertEquals(other, state.active)
  }

  @Test
  fun closingTheCallersTabAsksWhileOneOfItsWorkersRuns() {
    val caller = create()
    start(caller)
    val run = state.runs.getValue(RunId(1))
    send(run.terminal, TerminalEvent.ForegroundChanged("codex", isShell = false))
    send(run.terminal, report(State.WORKING))
    store.run(Command.CloseTab(tabOf(caller)))
    assertEquals(PendingClose(tabOf(caller)), state.overlays.pendingClose)
    assertTrue(host.closed.isEmpty())

    store.run(Command.ConfirmCloseTab)
    assertEquals(setOf(caller, run.terminal), host.closed.toSet())
  }

  @Test
  fun theShellInTheCallersTabExitingClosesItsWorkers() {
    val caller = create()
    store.run(Command.CreateTab())
    val other = state.active!!
    start(caller)
    val run = state.runs.getValue(RunId(1))
    send(caller, TerminalEvent.Exited(0))
    assertEquals(listOf(other), state.currentWorkspace!!.tabs.map { it.terminal })
    assertEquals(listOf(run.terminal), host.closed)
  }

  @Test
  fun theCallersAgentExitingClosesItsWorkersAndLeavesTheCallersTab() {
    val caller = create()
    send(caller, TerminalEvent.ForegroundChanged("claude", isShell = false))
    send(caller, report(State.WORKING))
    start(caller)
    val run = state.runs.getValue(RunId(1))
    store.run(Command.SelectTab(run.tab))
    send(caller, TerminalEvent.ForegroundChanged("fish", isShell = true))
    assertEquals(listOf(caller), state.currentWorkspace!!.tabs.map { it.terminal })
    assertEquals(listOf(run.terminal), host.closed)
    assertNull(state.shownWorker)
    assertEquals(caller, state.active)
  }

  @Test
  fun theCallersAgentExitingClosesItsWorkersAfterThePromptEndedItsRecords() {
    val caller = create()
    send(caller, TerminalEvent.ForegroundChanged("claude", isShell = false))
    send(caller, report(State.WORKING))
    start(caller)
    val run = state.runs.getValue(RunId(1))
    send(caller, TerminalEvent.PromptStarted)
    send(caller, TerminalEvent.ForegroundChanged("fish", isShell = true))
    assertEquals(listOf(caller), state.currentWorkspace!!.tabs.map { it.terminal })
    assertEquals(listOf(run.terminal), host.closed)
  }

  @Test
  fun theShellComingBackAfterNikolTypedIntoItLeavesTheWorkers() {
    val caller = create()
    send(caller, TerminalEvent.ForegroundChanged("claude", isShell = false))
    send(caller, report(State.WORKING))
    send(caller, TerminalEvent.ForegroundChanged("fish", isShell = true))
    start(caller)
    send(caller, TerminalEvent.ForegroundChanged("nikol", isShell = false))
    send(caller, TerminalEvent.ForegroundChanged("fish", isShell = true))
    assertEquals(2, state.currentWorkspace!!.tabs.size)
    assertTrue(host.closed.isEmpty())
  }

  @Test
  fun aReportFromAProgramNikolNeverSawInTheForegroundLeavesTheWorkers() {
    val caller = create()
    start(caller)
    send(caller, report(State.WORKING))
    send(caller, TerminalEvent.ForegroundChanged("nikol", isShell = false))
    send(caller, TerminalEvent.ForegroundChanged("fish", isShell = true))
    assertEquals(2, state.currentWorkspace!!.tabs.size)
    assertTrue(host.closed.isEmpty())
  }

  @Test
  fun theShellReportedAgainWithoutAnAgentBetweenLeavesTheWorkers() {
    val caller = create()
    start(caller)
    send(caller, TerminalEvent.ForegroundChanged("fish", isShell = true))
    assertEquals(2, state.currentWorkspace!!.tabs.size)
    assertTrue(host.closed.isEmpty())
  }

  @Test
  fun aWorkersAgentExitingClosesNothing() {
    val caller = create()
    start(caller)
    val run = state.runs.getValue(RunId(1))
    send(run.terminal, TerminalEvent.ForegroundChanged("codex", isShell = false))
    send(run.terminal, report(State.WORKING))
    send(run.terminal, TerminalEvent.ForegroundChanged("fish", isShell = true))
    assertEquals(2, state.currentWorkspace!!.tabs.size)
    assertTrue(host.closed.isEmpty())
  }

  @Test
  fun selectingAWorkerShowsItOverItsCallerAndTakesTheInput() {
    val caller = create()
    start(caller)
    val run = state.runs.getValue(RunId(1))
    store.run(Command.SelectTab(run.tab))
    assertEquals(run.tab, state.shownWorker)
    assertEquals(tabOf(caller), state.currentWorkspace!!.activeTab)
    assertEquals(run.terminal, state.active)
    assertTrue(state.isShown(run.tab))

    store.run(Command.HideWorker)
    assertNull(state.shownWorker)
    assertEquals(caller, state.active)
  }

  @Test
  fun steppingThroughTabsPassesOverWorkers() {
    val caller = create()
    store.run(Command.CreateTab())
    val other = state.active!!
    store.run(Command.SelectTab(tabOf(caller)))
    start(caller)
    store.run(Command.NextTab)
    assertEquals(other, state.active)
    store.run(Command.PreviousTab)
    assertEquals(caller, state.active)
  }

  @Test
  fun aWaitingWorkerIsShownOverItsCaller() {
    val caller = create()
    start(caller)
    val run = state.runs.getValue(RunId(1))
    send(run.terminal, report(State.BLOCKED))
    store.run(Command.NextWaitingTab)
    assertEquals(run.tab, state.shownWorker)
    assertEquals(run.terminal, state.active)
  }

  @Test
  fun closingTheTabNextToAWorkerMakesItsCallerActiveRatherThanTheWorker() {
    val caller = create()
    store.run(Command.CreateTab())
    val other = state.active!!
    start(caller)
    store.run(Command.CloseTab(tabOf(other)))
    assertEquals(caller, state.active)
  }

  @Test
  fun switchingWorkspacesHidesTheWorker() {
    val caller = create()
    start(caller)
    store.run(Command.SelectTab(state.runs.getValue(RunId(1)).tab))
    create()
    assertNull(state.shownWorker)
  }

  @Test
  fun closingWithoutNamingATabClosesTheShownWorkerRatherThanItsCaller() {
    val caller = create()
    start(caller)
    val run = state.runs.getValue(RunId(1))
    store.run(Command.SelectTab(run.tab))
    store.run(Command.CloseTab())
    assertEquals(listOf(caller), state.currentWorkspace!!.tabs.map { it.terminal })
    assertNull(state.shownWorker)
  }

  @Test
  fun theWorkersTitleNamesTheAgentThatStartedIt() {
    val caller = create()
    send(caller, TerminalEvent.ForegroundChanged("codex", isShell = false))
    send(caller, report(State.WORKING))
    start(caller)
    val run = state.runs.getValue(RunId(1))
    val workspace = state.currentWorkspace!!
    val title = state.workerTitle(workspace, workspace.tabs.first { it.id == run.tab })
    assertTrue(title.endsWith("started by ${state.agentGroups.single().agents.single().row.name}"), title)
  }

  @Test
  fun theWorkersTitleShowsNoInvisibleCharacters() {
    val caller = create()
    start(caller)
    val run = state.runs.getValue(RunId(1))
    send(run.terminal, TerminalEvent.ForegroundChanged("codex", isShell = false))
    send(run.terminal, TerminalEvent.StatusReported(ProgramStatus(State.WORKING, ProgramStatus.Kind.NONE, null, "", "co\u202Edex", "", "")))
    val workspace = state.currentWorkspace!!
    val title = state.workerTitle(workspace, workspace.tabs.first { it.id == run.tab })
    assertTrue('\u202E' !in title, title)
  }

  @Test
  fun aTabIsNumberedAmongTheTabsTheBarShows() {
    val caller = create()
    store.run(Command.CreateTab())
    val other = state.active!!
    store.run(Command.SelectTab(tabOf(caller)))
    start(caller)
    val workspace = state.currentWorkspace!!
    assertEquals(listOf(caller, state.runs.getValue(RunId(1)).terminal, other), workspace.tabs.map { it.terminal })
    assertEquals("Tab 2", state.tabName(workspace, workspace.tabs.last()))
  }

  private fun tabOf(terminal: TerminalId): TabId = state.workspaces.flatMap { it.tabs }.first { it.terminal == terminal }.id
}
