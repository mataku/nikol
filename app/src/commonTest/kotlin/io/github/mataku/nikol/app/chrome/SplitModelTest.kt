package io.github.mataku.nikol.app.chrome

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.app.git.PanePlace
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Axis
import io.github.mataku.nikol.app.state.Split
import io.github.mataku.nikol.app.state.SplitNode.Branch
import io.github.mataku.nikol.app.state.SplitNode.Leaf
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SplitModelTest {
  private val tabs = (1..3).map { Tab(TabId(it), TerminalId(it * 10)) }
  private val root = Branch(Axis.HORIZONTAL, 0.5f, Leaf(TabId(1)), Leaf(TabId(2)))
  private val workspace = Workspace(WorkspaceId(1), tabs, TabId(2), splits = listOf(Split(root, TabId(2))))
  private val state = AppState(workspaces = listOf(workspace), activeWorkspace = workspace.id)

  @Test
  fun aSplitTabShowsItsTreeWithEachPanesTerminal() {
    val headers = mapOf(TabId(1) to PaneHeaderModel(), TabId(2) to PaneHeaderModel())
    assertEquals(SplitModel(root, TabId(2), mapOf(TabId(1) to TerminalId(10), TabId(2) to TerminalId(20)), headers), state.splitModel())
  }

  @Test
  fun aTabOfOnePaneIsALeaf() {
    val single = state.copy(workspaces = listOf(workspace.copy(activeTab = TabId(3))))
    assertEquals(SplitModel(Leaf(TabId(3)), TabId(3), mapOf(TabId(3) to TerminalId(30)), mapOf(TabId(3) to PaneHeaderModel())), single.splitModel())
  }

  @Test
  fun noWorkspaceShowsNothing() {
    assertNull(AppState().splitModel())
  }

  @Test
  fun aTitleChangeLeavesTheModelEqual() {
    val before = state.copy(terminals = mapOf(TerminalId(10) to TerminalInfo(title = "⠋")))
    val after = state.copy(terminals = mapOf(TerminalId(10) to TerminalInfo(title = "⠙")))
    assertEquals(before.splitModel(), after.splitModel())
  }

  @Test
  fun eachPaneHeaderShowsItsPlaceWithoutInvisibleCharacters() {
    val placed = state.copy(terminals = mapOf(TerminalId(20) to TerminalInfo(place = PanePlace("nikol/.claude/worktrees/x", "feature/\u202Ex"))))
    assertEquals(PaneHeaderModel(place = "nikol/.claude/worktrees/x", branch = "feature/x"), placed.splitModel()?.headers?.get(TabId(2)))
  }

  @Test
  fun aPlaceWithALineBreakShowsAsOneLine() {
    val placed = state.copy(terminals = mapOf(TerminalId(20) to TerminalInfo(place = PanePlace("safe\nnikol", null))))
    assertEquals("safe nikol", placed.splitModel()?.headers?.get(TabId(2))?.place)
  }

  @Test
  fun aPaneHeaderShowsTheAgentRunningInIt() {
    val records = AgentRecords().report(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""), 1)
    val running = state.copy(terminals = mapOf(TerminalId(10) to TerminalInfo(agent = records, foregroundIsShell = false)))
    assertEquals("claude-code", running.splitModel()?.headers?.get(TabId(1))?.agent)
  }

  @Test
  fun aHeaderWithRoomShowsPlaceAndBranchWhole() {
    assertEquals(80 to 50, headerTextWidths(available = 200, place = 80, branch = 50, placeMinimum = 30))
  }

  @Test
  fun aNarrowHeaderShortensThePlaceBeforeTheBranch() {
    assertEquals(50 to 50, headerTextWidths(available = 100, place = 80, branch = 50, placeMinimum = 30))
    assertEquals(30 to 30, headerTextWidths(available = 60, place = 80, branch = 50, placeMinimum = 30))
  }

  @Test
  fun aHeaderNarrowerThanThePlaceMinimumShowsOnlyThePlace() {
    assertEquals(20 to 0, headerTextWidths(available = 20, place = 80, branch = 50, placeMinimum = 30))
  }

  @Test
  fun aShortPlaceKeepsItsOwnWidthWhileTheBranchShrinks() {
    assertEquals(10 to 30, headerTextWidths(available = 40, place = 10, branch = 50, placeMinimum = 30))
  }

  @Test
  fun aDraggedBorderStopsWhereASideWouldGetTooSmall() {
    assertEquals(0.25f, draggedRatio(0.5f, -100f, 400f, 50f, 50f))
    assertEquals(0.125f, draggedRatio(0.5f, -300f, 400f, 50f, 50f))
    assertEquals(0.875f, draggedRatio(0.5f, 300f, 400f, 50f, 50f))
  }

  @Test
  fun aBorderTooSmallForBothMinimaDoesNotMove() {
    assertNull(draggedRatio(0.5f, 10f, 80f, 50f, 50f))
    assertNull(draggedRatio(0.5f, 10f, 0f, 0f, 0f))
  }
}
