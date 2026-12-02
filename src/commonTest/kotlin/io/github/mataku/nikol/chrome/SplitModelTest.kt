package io.github.mataku.nikol.chrome

import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Axis
import io.github.mataku.nikol.state.Split
import io.github.mataku.nikol.state.SplitNode.Branch
import io.github.mataku.nikol.state.SplitNode.Leaf
import io.github.mataku.nikol.state.Tab
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.Workspace
import io.github.mataku.nikol.state.WorkspaceId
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
    assertEquals(SplitModel(root, TabId(2), mapOf(TabId(1) to TerminalId(10), TabId(2) to TerminalId(20))), state.splitModel())
  }

  @Test
  fun aTabOfOnePaneIsALeaf() {
    val single = state.copy(workspaces = listOf(workspace.copy(activeTab = TabId(3))))
    assertEquals(SplitModel(Leaf(TabId(3)), TabId(3), mapOf(TabId(3) to TerminalId(30))), single.splitModel())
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
