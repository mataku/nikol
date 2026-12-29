package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.project.ProjectId
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.WorkspaceOrder
import kotlin.test.Test
import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.app.delegation.AgentRun
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertSame

class WorkspaceOrderTest {
  private fun workspace(n: Int, rank: Int = 0) = Workspace(WorkspaceId(n), listOf(Tab(TabId(n), TerminalId(n))), TabId(n), updateRank = rank)

  private fun stateOf(vararg workspaces: Workspace, order: WorkspaceOrder = WorkspaceOrder.RECENT) = AppState(
    workspaces = workspaces.toList(),
    activeWorkspace = workspaces.first().id,
    terminals = workspaces.associate { TerminalId(it.id.value) to TerminalInfo() },
    settings = Settings(workspaceOrder = order),
  )

  private fun AppState.shownOrder() = orderedWorkspaces().map { it.id.value }

  @Test
  fun theManualOrderIgnoresWhichWasUpdatedLast() {
    assertEquals(listOf(1, 2, 3), stateOf(workspace(1, 1), workspace(2, 3), workspace(3, 2), order = WorkspaceOrder.MANUAL).shownOrder())
  }

  @Test
  fun theRecentOrderPutsTheWorkspaceUpdatedLastFirst() {
    assertEquals(listOf(2, 3, 1), stateOf(workspace(1, 1), workspace(2, 3), workspace(3, 2)).shownOrder())
  }

  @Test
  fun workspacesNeverUpdatedFollowInTheManualOrder() {
    assertEquals(listOf(3, 1, 2, 4), stateOf(workspace(1), workspace(2), workspace(3, 1), workspace(4)).shownOrder())
  }

  @Test
  fun typingBringsAWorkspaceToTheTopAndLeavesTheManualOrder() {
    val typed = stateOf(workspace(1, 2), workspace(2, 1), workspace(3)).withTypedIn(TerminalId(3))
    assertEquals(listOf(3, 1, 2), typed.shownOrder())
    assertEquals(listOf(1, 2, 3), typed.workspaces.map { it.id.value })
  }

  // Every key typed asks, so a new state here would wake everything that follows the state on each key.
  @Test
  fun typingInTheTopWorkspaceOrAnUnknownTerminalChangesNothing() {
    val state = stateOf(workspace(1, 1), workspace(2, 2))
    assertSame(state, state.withTypedIn(TerminalId(2)))
    assertSame(state, state.withTypedIn(TerminalId(9)))
  }

  // A program in a tab can report that it stopped as often as it likes, so without the limit it could keep its workspace first.
  @Test
  fun anAgentStoppingMovesItsWorkspaceUpOnceUntilTheUserTypesThereAgain() {
    val stopped = stateOf(workspace(1, 2), workspace(2, 1)).withAgentStopped(TerminalId(2))
    assertEquals(listOf(2, 1), stopped.shownOrder())
    val elsewhere = stopped.withTypedIn(TerminalId(1))
    assertEquals(listOf(1, 2), elsewhere.shownOrder())
    assertSame(elsewhere, elsewhere.withAgentStopped(TerminalId(2)))
    assertEquals(listOf(2, 1), elsewhere.withTypedIn(TerminalId(2)).withTypedIn(TerminalId(1)).withAgentStopped(TerminalId(2)).shownOrder())
  }

  @Test
  fun aWorkerStoppingMovesNothing() {
    val state = stateOf(workspace(1, 2), workspace(2, 1)).let { it.copy(terminals = it.terminals + (TerminalId(2) to TerminalInfo(worker = true))) }
    assertSame(state, state.withAgentStopped(TerminalId(2)))
  }

  private fun records(vararg states: Pair<String, State>) =
    states.foldIndexed(AgentRecords()) { index, records, (id, state) -> records.report(ProgramStatus(state, ProgramStatus.Kind.NONE, null, id, "claude-code", "", ""), index.toLong()) }

  @Test
  fun anAgentStoppedWhenItsRowWentFromWorkingToDoneErrorOrBlocked() {
    val working = records("" to State.WORKING)
    for (state in listOf(State.DONE, State.ERROR, State.BLOCKED)) assertTrue(agentStopped(working, records("" to state)), "$state")
    for (state in listOf(State.WORKING, State.IDLE)) assertFalse(agentStopped(working, records("" to state)), "$state")
    assertFalse(agentStopped(working, AgentRecords()))
  }

  // A tab restored at a launch holds no record until its agent reports, and its first report is often that it is done.
  @Test
  fun anAgentNotSeenWorkingDidNotStop() {
    assertFalse(agentStopped(AgentRecords(), records("" to State.DONE)))
    assertFalse(agentStopped(records("" to State.BLOCKED), records("" to State.DONE)))
  }

  @Test
  fun onlyTheRowsOfTheTabCountNotWhatRunsUnderThem() {
    val before = records("" to State.WORKING, "task" to State.WORKING)
    assertFalse(agentStopped(before, records("" to State.WORKING, "task" to State.DONE)))
    assertTrue(agentStopped(records("a" to State.WORKING, "b" to State.WORKING), records("a" to State.WORKING, "b" to State.DONE)))
  }

  @Test
  fun anUnnamedWorkspaceKeepsItsNumberWhereverItShows() {
    assertEquals(listOf("Workspace 2", "Workspace 1"), stateOf(workspace(1, 1), workspace(2, 2)).namedWorkspaces().map { it.second })
  }

  @Test
  fun closingTheActiveWorkspaceShowsTheOneBelowItInTheOrderShown() {
    val state = stateOf(workspace(1, 2), workspace(2, 3), workspace(3, 1))
    assertEquals(WorkspaceId(3), state.withoutWorkspace(state.workspaces.first()).activeWorkspace)
  }

  private fun project(n: Int, rank: Int = 0) = workspace(n, rank).copy(project = WorkspaceProject(ProjectId("$n".repeat(32)), TabId(n)))

  @Test
  fun projectsComeInASectionOfTheirOwnInEitherOrder() {
    val workspaces = arrayOf(workspace(1, 4), project(2, 1), workspace(3, 2), project(4, 3))
    assertEquals(listOf(2, 4, 1, 3), stateOf(*workspaces, order = WorkspaceOrder.MANUAL).shownOrder())
    assertEquals(listOf(4, 2, 1, 3), stateOf(*workspaces).shownOrder())
    assertEquals(listOf(1, 3, 4, 2), stateOf(*workspaces).copy(projectsBelow = true).shownOrder())
  }

  @Test
  fun theNamesFollowTheSectionsAndKeepTheirNumbers() {
    val named = stateOf(workspace(1), project(2), order = WorkspaceOrder.MANUAL).namedWorkspaces()
    assertEquals(listOf(2 to "Workspace 2", 1 to "Workspace 1"), named.map { (workspace, name) -> workspace.id.value to name })
  }

  private fun tabsOf(vararg ranks: Int, rank: Int = 1) = stateOf(
    Workspace(WorkspaceId(1), ranks.mapIndexed { index, tabRank -> Tab(TabId(index + 1), TerminalId(index + 1), tabRank) }, TabId(1), updateRank = rank),
  ).let { state -> state.copy(terminals = ranks.indices.associate { TerminalId(it + 1) to TerminalInfo() }) }

  private fun AppState.tabRanks() = workspaces.first().tabs.map { it.updateRank }

  @Test
  fun typingRaisesTheTabAlsoWhenItsWorkspaceIsTheTopOne() {
    val typed = tabsOf(2, 1, 0).withTypedIn(TerminalId(2))
    assertEquals(listOf(2, 3, 0), typed.tabRanks())
    assertEquals(listOf(1, 2, 3), typed.workspaces.first().tabs.map { it.id.value })
    assertSame(typed, typed.withTypedIn(TerminalId(2)))
  }

  @Test
  fun anAgentStoppingRaisesItsTabOnceUntilTheUserTypesThereAgain() {
    val stopped = tabsOf(2, 1).withAgentStopped(TerminalId(2))
    assertEquals(listOf(2, 3), stopped.tabRanks())
    val elsewhere = stopped.withTypedIn(TerminalId(1))
    assertSame(elsewhere, elsewhere.withAgentStopped(TerminalId(2)))
  }

  // The sidebar shows a worker under the agent that started it, so a rank of its own would show nowhere.
  @Test
  fun typingInAWorkerRaisesTheTabOfTheAgentThatStartedIt() {
    val run = AgentRun(RunId(1), "codex", TabId(3), TerminalId(3), "/runs/1-1", true, phaseSince = 0, workspace = WorkspaceId(1), caller = TabId(1))
    assertEquals(listOf(3, 2, 0), tabsOf(1, 2, 0).copy(runs = mapOf(run.id to run)).withTypedIn(TerminalId(3)).tabRanks())
  }
}
