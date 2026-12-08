package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.delegation.AgentRun
import io.github.mataku.nikol.app.delegation.RunId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class MovesTest {
  private fun tab(n: Int) = Tab(TabId(n), TerminalId(n))

  private fun stateOf(vararg workspaces: Workspace, runs: List<AgentRun> = emptyList()) = AppState(
    terminals = workspaces.flatMap { it.tabs }.associate { it.terminal to TerminalInfo() },
    workspaces = workspaces.toList(),
    activeWorkspace = workspaces.first().id,
    runs = runs.associateBy { it.id },
  )

  private fun worker(run: Int, tab: Int, caller: Int) =
    AgentRun(RunId(run), "claude", TabId(tab), TerminalId(tab), "/runs/$run", reportsStatus = true, phaseSince = 0, workspace = WorkspaceId(1), caller = TabId(caller))

  private fun split(vararg panes: Int) = Split(
    panes.drop(1).fold(SplitNode.Leaf(TabId(panes.first())) as SplitNode) { node, pane -> SplitNode.Branch(Axis.HORIZONTAL, 0.5f, node, SplitNode.Leaf(TabId(pane))) },
    TabId(panes.first()),
  )

  private val three = stateOf(
    Workspace(WorkspaceId(1), listOf(tab(1)), TabId(1)),
    Workspace(WorkspaceId(2), listOf(tab(2)), TabId(2)),
    Workspace(WorkspaceId(3), listOf(tab(3)), TabId(3)),
  )

  private fun AppState.workspaceOrder() = workspaces.map { it.id.value }

  private fun AppState.tabOrder() = workspaces.first().tabs.map { it.id.value }

  @Test
  fun aWorkspaceMovesRightBeforeTheOneNamed() {
    assertEquals(listOf(3, 1, 2), three.withWorkspaceMoved(WorkspaceId(3), WorkspaceId(1)).workspaceOrder())
    assertEquals(listOf(2, 1, 3), three.withWorkspaceMoved(WorkspaceId(1), WorkspaceId(3)).workspaceOrder())
  }

  @Test
  fun aWorkspaceMovedBeforeNothingGoesToTheEnd() {
    assertEquals(listOf(2, 3, 1), three.withWorkspaceMoved(WorkspaceId(1), null).workspaceOrder())
  }

  @Test
  fun movingAWorkspaceKeepsTheActiveOne() {
    assertEquals(WorkspaceId(1), three.withWorkspaceMoved(WorkspaceId(1), null).activeWorkspace)
  }

  @Test
  fun aWorkspaceMoveThatNamesAnUnknownWorkspaceOrItselfChangesNothing() {
    assertSame(three, three.withWorkspaceMoved(WorkspaceId(9), WorkspaceId(1)))
    assertSame(three, three.withWorkspaceMoved(WorkspaceId(1), WorkspaceId(9)))
    assertSame(three, three.withWorkspaceMoved(WorkspaceId(2), WorkspaceId(2)))
  }

  @Test
  fun aWorkspaceMoveThatLeavesTheOrderAsItWasChangesNothing() {
    assertSame(three, three.withWorkspaceMoved(WorkspaceId(1), WorkspaceId(2)))
    assertSame(three, three.withWorkspaceMoved(WorkspaceId(3), null))
  }

  private val tabs = stateOf(Workspace(WorkspaceId(1), listOf(tab(1), tab(2), tab(3)), TabId(2)))

  @Test
  fun aTabMovesRightBeforeTheOneNamed() {
    assertEquals(listOf(3, 1, 2), tabs.withTabMoved(TabId(3), TabId(1)).tabOrder())
  }

  @Test
  fun aTabMovedBeforeNothingGoesToTheEnd() {
    assertEquals(listOf(2, 3, 1), tabs.withTabMoved(TabId(1), null).tabOrder())
  }

  @Test
  fun movingATabKeepsTheActiveOne() {
    assertEquals(TabId(2), tabs.withTabMoved(TabId(2), null).workspaces.first().activeTab)
  }

  private val splitTabs = stateOf(Workspace(WorkspaceId(1), listOf(tab(1), tab(2), tab(3), tab(4)), TabId(1), splits = listOf(split(1, 2))))

  @Test
  fun anyPaneOfASplitTabMovesEveryPaneOfIt() {
    assertEquals(listOf(3, 4, 1, 2), splitTabs.withTabMoved(TabId(2), null).tabOrder())
  }

  @Test
  fun aTabMovedBeforeAPaneOfASplitTabGoesBeforeTheWholeTab() {
    assertEquals(listOf(4, 1, 2, 3), splitTabs.withTabMoved(TabId(4), TabId(2)).tabOrder())
  }

  @Test
  fun aSplitTabKeepsItsTreeWhenItMoves() {
    assertEquals(splitTabs.workspaces.first().splits, splitTabs.withTabMoved(TabId(1), null).workspaces.first().splits)
  }

  @Test
  fun aPaneMovedBeforeAnotherPaneOfItsOwnTabChangesNothing() {
    assertSame(splitTabs, splitTabs.withTabMoved(TabId(2), TabId(1)))
  }

  @Test
  fun theWorkersOfATabMoveWithIt() {
    val state = stateOf(Workspace(WorkspaceId(1), listOf(tab(1), tab(5), tab(2), tab(3)), TabId(1)), runs = listOf(worker(1, tab = 5, caller = 1)))
    assertEquals(listOf(2, 3, 1, 5), state.withTabMoved(TabId(1), null).tabOrder())
  }

  @Test
  fun workersApartFromTheirCallerMoveWithItInTheirOwnOrder() {
    val state = stateOf(
      Workspace(WorkspaceId(1), listOf(tab(1), tab(5), tab(2), tab(6), tab(3)), TabId(1), splits = listOf(split(1, 2))),
      runs = listOf(worker(1, tab = 5, caller = 1), worker(2, tab = 6, caller = 2)),
    )
    assertEquals(listOf(3, 1, 5, 2, 6), state.withTabMoved(TabId(1), null).tabOrder())
  }

  @Test
  fun aTabMovedBeforeATabWithWorkersGoesBeforeItsFirstTab() {
    val state = stateOf(Workspace(WorkspaceId(1), listOf(tab(1), tab(5), tab(2)), TabId(1)), runs = listOf(worker(1, tab = 5, caller = 1)))
    assertEquals(listOf(2, 1, 5), state.withTabMoved(TabId(2), TabId(1)).tabOrder())
  }

  @Test
  fun aWorkerAloneDoesNotMoveNorTakeATabBeforeIt() {
    val state = stateOf(Workspace(WorkspaceId(1), listOf(tab(1), tab(5), tab(2)), TabId(1)), runs = listOf(worker(1, tab = 5, caller = 1)))
    assertSame(state, state.withTabMoved(TabId(5), null))
    assertSame(state, state.withTabMoved(TabId(2), TabId(5)))
  }

  @Test
  fun aTabMoveThatNamesAnUnknownTabOrOneInAnotherWorkspaceChangesNothing() {
    val state = stateOf(Workspace(WorkspaceId(1), listOf(tab(1), tab(2)), TabId(1)), Workspace(WorkspaceId(2), listOf(tab(3)), TabId(3)))
    assertSame(state, state.withTabMoved(TabId(9), null))
    assertSame(state, state.withTabMoved(TabId(1), TabId(9)))
    assertSame(state, state.withTabMoved(TabId(1), TabId(3)))
    assertSame(state, state.withTabMoved(TabId(1), TabId(1)))
  }

  @Test
  fun aTabMoveThatLeavesTheOrderAsItWasChangesNothing() {
    assertSame(tabs, tabs.withTabMoved(TabId(1), TabId(2)))
    assertSame(tabs, tabs.withTabMoved(TabId(3), null))
  }
}
