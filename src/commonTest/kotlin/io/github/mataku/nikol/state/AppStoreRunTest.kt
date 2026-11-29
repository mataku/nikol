package io.github.mataku.nikol.state

import io.github.mataku.nikol.run.RunId
import io.github.mataku.nikol.run.RunPhase
import io.github.mataku.nikol.terminal.Foreground
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.terminal.ProgramStatus.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppStoreRunTest {
  private val host = FakeHost()
  private val posted = ArrayList<() -> Unit>()
  private var now = 1_000L
  private val store = AppStore(host, FakeClipboard(), clock = { now }) { posted += it }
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
    store.run(Command.StartRun(id, caller, "codex", reportsStatus = true, folder = "/runs/1-100", directory = "/src/app"))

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
    assertEquals("sh '/runs/1-100/start.sh'\r", host.inputs[run.terminal])
    assertEquals(1_000L, run.phaseSince)
    assertEquals(RunPhase.STARTING, run.phase)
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
    host.probes[worker] = TerminalProbe(null, Foreground(7, "codex", isShell = false))
    now = 9_000
    store.run(Command.SendToRun(RunId(1), "Fix the review comments."))
    assertEquals(listOf(worker to "Fix the review comments."), host.submitted)
    val run = state.runs.getValue(RunId(1))
    assertEquals(9_000L, run.phaseSince)
    assertNull(run.lastState)
  }

  @Test
  fun sendTypesNothingWhenTheSystemAlreadyHasTheShellBack() {
    val caller = create()
    start(caller)
    val worker = state.runs.getValue(RunId(1)).terminal
    send(worker, TerminalEvent.ForegroundChanged("codex", isShell = false))
    host.probes[worker] = TerminalProbe(null, Foreground(3, "fish", isShell = true))
    store.run(Command.SendToRun(RunId(1), "rm -rf ~"))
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
    store.run(Command.SendToRun(RunId(1), "rm -rf ~"))
    assertTrue(host.submitted.isEmpty())
  }
}
