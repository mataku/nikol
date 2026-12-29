package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.app.delegation.AgentRun
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.settings.core.DockBadgeSettings
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
import kotlin.test.Test
import kotlin.test.assertEquals

class WaitingTabsTest {
  private fun records(vararg reports: Pair<String, State>): AgentRecords =
    reports.foldIndexed(AgentRecords()) { order, records, (id, state) ->
      records.report(ProgramStatus(state, ProgramStatus.Kind.NONE, null, id, "claude-code", "", ""), order.toLong())
    }

  private fun state(vararg workspaces: List<AgentRecords>, extra: Map<TerminalId, TerminalInfo> = emptyMap()): AppState {
    var next = 0
    val terminals = mutableMapOf<TerminalId, TerminalInfo>()
    val built = workspaces.mapIndexed { index, agents ->
      val tabs = agents.map { agent ->
        next += 1
        terminals[TerminalId(next)] = TerminalInfo(agent = agent)
        Tab(TabId(next), TerminalId(next))
      }
      Workspace(WorkspaceId(index + 1), tabs, tabs.first().id)
    }
    return AppState(terminals = terminals + extra, workspaces = built, activeWorkspace = built.firstOrNull()?.id)
  }

  @Test
  fun noAgentsWaitCountsZero() {
    assertEquals(0, state(listOf(AgentRecords(), records("" to State.WORKING))).waitingTabCount)
  }

  @Test
  fun countsEachTabWithABlockedAgent() {
    assertEquals(2, state(listOf(records("" to State.BLOCKED), records("" to State.BLOCKED), records("" to State.IDLE))).waitingTabCount)
  }

  @Test
  fun aTabWithSeveralBlockedAgentsCountsOnce() {
    assertEquals(1, state(listOf(records("a" to State.BLOCKED, "a/1" to State.BLOCKED, "b" to State.BLOCKED))).waitingTabCount)
  }

  @Test
  fun unreadDoneAndErrorAreNotCounted() {
    assertEquals(0, state(listOf(records("" to State.DONE), records("" to State.ERROR))).waitingTabCount)
  }

  @Test
  fun countsTabsInEveryWorkspace() {
    assertEquals(2, state(listOf(records("" to State.BLOCKED)), listOf(records("" to State.BLOCKED))).waitingTabCount)
  }

  @Test
  fun countsWorkerTabs() {
    val base = state(listOf(records("" to State.WORKING), records("" to State.BLOCKED)))
    val worker = base.workspaces.single().tabs[1]
    val run = AgentRun(RunId(1), agent = "claude", tab = worker.id, terminal = worker.terminal, folder = "", reportsStatus = true, phaseSince = 0, caller = TabId(1))
    val withWorker = base.copy(runs = mapOf(run.id to run))
    assertEquals(setOf(worker.id), withWorker.workerTabs)
    assertEquals(1, withWorker.waitingTabCount)
  }

  @Test
  fun theDockGetsTheCountUnlessTurnedOff() {
    val waiting = state(listOf(records("" to State.BLOCKED)))
    assertEquals(1, waiting.waitingDockCount)
    assertEquals(0, waiting.copy(settings = Settings(dockBadge = DockBadgeSettings(waitingAgents = false))).waitingDockCount)
  }

  @Test
  fun terminalsOutsideAnyWorkspaceAreNotCounted() {
    val closed = mapOf(TerminalId(99) to TerminalInfo(agent = records("" to State.BLOCKED)))
    assertEquals(0, state(listOf(AgentRecords()), extra = closed).waitingTabCount)
  }
}
