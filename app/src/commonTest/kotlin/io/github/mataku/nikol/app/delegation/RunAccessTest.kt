package io.github.mataku.nikol.app.delegation

import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RunAccessTest {
  // Workspace 1: the caller's agent in tab 1 and its worker in tab 2. Workspace 2: an agent in tab 3.
  private val run = AgentRun(RunId(1), "codex", TabId(2), TerminalId(2), "/runs/1", reportsStatus = true, phaseSince = 0, workspace = WorkspaceId(1), caller = TabId(1))
  private val state = AppState(
    terminals = mapOf(
      TerminalId(1) to TerminalInfo(foregroundIsShell = false),
      TerminalId(2) to TerminalInfo(foregroundIsShell = false, worker = true),
      TerminalId(3) to TerminalInfo(foregroundIsShell = false),
    ),
    workspaces = listOf(
      Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1)), Tab(TabId(2), TerminalId(2))), TabId(1)),
      Workspace(WorkspaceId(2), listOf(Tab(TabId(3), TerminalId(3))), TabId(3)),
    ),
    runs = mapOf(run.id to run),
  )

  @Test
  fun aWorkerCanOnlyAskAndOnlyAWorkerCanAsk() {
    assertEquals(CallCheck.ALLOWED, callCheck(worker = true, asks = true))
    assertEquals(CallCheck.WORKER_STEERS, callCheck(worker = true, asks = false))
    assertEquals(CallCheck.NOT_A_WORKER, callCheck(worker = false, asks = true))
    assertEquals(CallCheck.ALLOWED, callCheck(worker = false, asks = false))
  }

  @Test
  fun aTabIsAWorkerWhileItsRunLastsAndAfterIt() {
    assertTrue(state.isWorker(TerminalId(2)))
    assertTrue(state.copy(runs = emptyMap()).isWorker(TerminalId(2)))
    assertFalse(state.isWorker(TerminalId(1)))
  }

  @Test
  fun aRunAnswersOnlyCallersInItsWorkspace() {
    assertEquals(run, state.ownRun(TerminalId(1), run.id))
    assertNull(state.ownRun(TerminalId(3), run.id))
    assertNull(state.ownRun(TerminalId(9), run.id))
    assertNull(state.ownRun(TerminalId(1), RunId(7)))
  }

  @Test
  fun aRunMadeWithoutAWorkspaceAnswersNobody() {
    val orphan = run.copy(workspace = null)
    assertNull(state.copy(runs = mapOf(orphan.id to orphan)).ownRun(TerminalId(1), orphan.id))
  }

  @Test
  fun theListHoldsTheRunsOfTheCallersWorkspaceWhoseTerminalLives() {
    val other = run.copy(id = RunId(2), workspace = WorkspaceId(2))
    val gone = run.copy(id = RunId(3), terminal = TerminalId(8))
    val first = run.copy(id = RunId(0))
    val withMore = state.copy(runs = listOf(run, other, gone, first).associateBy { it.id })
    assertEquals(listOf(RunId(0), RunId(1)), withMore.listedRuns(TerminalId(1)).map { it.id })
    assertEquals(listOf(RunId(2)), withMore.listedRuns(TerminalId(3)).map { it.id })
    assertEquals(emptyList(), withMore.listedRuns(TerminalId(9)))
  }

  @Test
  fun theCallerIsPresentWhileItsAgentIsInFrontOfItsTab() {
    assertTrue(state.callerPresent(run.id))
    val shell = state.copy(terminals = state.terminals + (TerminalId(1) to TerminalInfo(foregroundIsShell = true)))
    assertFalse(shell.callerPresent(run.id))
    val closed = state.copy(workspaces = listOf(state.workspaces[0].copy(tabs = listOf(Tab(TabId(2), TerminalId(2))), activeTab = TabId(2))))
    assertFalse(closed.callerPresent(run.id))
    assertFalse(state.callerPresent(RunId(7)))
  }

  @Test
  fun aRunTakesTextOnlyWhileItsAgentIsInFrontOfItsTab() {
    assertTrue(state.runAgentInFront(run))
    assertFalse(state.copy(terminals = state.terminals + (TerminalId(2) to TerminalInfo(foregroundIsShell = true))).runAgentInFront(run))
    assertFalse(state.copy(workspaces = listOf(state.workspaces[1])).runAgentInFront(run))
  }

  @Test
  fun aRunIsNamedByItsPhaseThenItsLastState() {
    assertEquals("starting", run.stateName())
    assertEquals("working", run.copy(phase = RunPhase.WORKING).stateName())
    assertEquals("blocked", run.copy(phase = RunPhase.WORKING, lastState = ProgramStatus.State.BLOCKED).stateName())
  }
}
