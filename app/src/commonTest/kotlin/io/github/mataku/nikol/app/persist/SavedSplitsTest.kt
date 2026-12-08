package io.github.mataku.nikol.app.persist

import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Axis
import io.github.mataku.nikol.app.state.Split
import io.github.mataku.nikol.app.state.SplitNode.Branch
import io.github.mataku.nikol.app.state.SplitNode.Leaf
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SavedSplitsTest {
  private fun leaf(tab: Int) = SavedNode(tab = tab)

  private fun branch(first: SavedNode, second: SavedNode, axis: String = "horizontal", ratio: Float = 0.5f) =
    SavedNode(axis = axis, ratio = ratio, first = first, second = second)

  // Tabs 0 | (1 / 2), focused on 2, and tab 3 on its own.
  private val split = SavedSplit(2, branch(leaf(0), branch(leaf(1), leaf(2), axis = "vertical", ratio = 0.3f)))
  private val tabs = List(4) { SavedTab("/t$it") }

  private fun loaded(workspace: SavedWorkspace): SavedWorkspace = (LayoutCodec.load(LayoutCodec.encode(SavedLayout(workspaces = listOf(workspace)))) as LayoutLoad.Loaded).layout.workspaces.single()

  @Test
  fun splitsLoadBackUnchanged() {
    val workspace = SavedWorkspace(2, tabs, splits = listOf(split))
    assertEquals(workspace, loaded(workspace))
  }

  @Test
  fun aFileWithoutSplitsLoadsEveryTabOnItsOwn() {
    val text = """{"version":1,"workspaces":[{"activeTab":0,"tabs":[{"directory":"/a"},{"directory":"/b"}]}]}"""
    val workspace = (LayoutCodec.load(text) as LayoutLoad.Loaded).layout.workspaces.single()
    assertTrue(workspace.splits.isEmpty())
  }

  @Test
  fun brokenSplitsAreDroppedAndTheTabsKept() {
    val broken = listOf(
      SavedSplit(0, branch(leaf(0), leaf(9))),
      SavedSplit(0, branch(leaf(0), leaf(0))),
      SavedSplit(0, branch(leaf(0), leaf(1), ratio = 1f)),
      SavedSplit(0, branch(leaf(0), leaf(1), axis = "diagonal")),
      SavedSplit(0, SavedNode(tab = 0, axis = "horizontal", ratio = 0.5f, first = leaf(1), second = leaf(2))),
      SavedSplit(0, leaf(0)),
    )
    broken.forEach { bad ->
      val workspace = loaded(SavedWorkspace(0, tabs, splits = listOf(split, bad)))
      assertTrue(workspace.splits.isEmpty(), "$bad")
      assertEquals(tabs, workspace.tabs)
    }
    assertTrue(loaded(SavedWorkspace(0, tabs, splits = listOf(split, SavedSplit(3, branch(leaf(3), leaf(0)))))).splits.isEmpty(), "a pane in two splits")
  }

  @Test
  fun aTreeDeeperThanTheLimitIsDropped() {
    val many = List(70) { SavedTab("/t$it") }
    val deep = (1 until 70).fold(leaf(0)) { node, tab -> branch(node, leaf(tab)) }
    assertTrue(loaded(SavedWorkspace(0, many, splits = listOf(SavedSplit(0, deep)))).splits.isEmpty())
  }

  @Test
  fun aFileNestedTooDeepToDecodeSafelyIsUnusable() {
    val deep = "[".repeat(100_000) + "]".repeat(100_000)
    assertEquals(LayoutLoad.Unusable, LayoutCodec.load("""{"version":1,"workspaces":[],"extra":$deep}"""))
  }

  @Test
  fun aFocusOutsideItsTreeGoesToTheFirstPane() {
    assertEquals(0, loaded(SavedWorkspace(0, tabs, splits = listOf(split.copy(focused = 3)))).splits.single().focused)
  }

  @Test
  fun aWorkerIsTakenOutOfItsTree() {
    val withWorker = tabs.mapIndexed { index, tab -> if (index == 1) tab.copy(worker = true) else tab }
    val workspace = loaded(SavedWorkspace(0, withWorker, splits = listOf(split)))
    assertEquals(listOf(SavedSplit(2, branch(leaf(0), leaf(2)))), workspace.splits)
    val two = loaded(SavedWorkspace(0, withWorker, splits = listOf(SavedSplit(0, branch(leaf(0), leaf(1))))))
    assertTrue(two.splits.isEmpty(), "a tree of one pane is no split")
  }

  @Test
  fun keepingTabsMovesTheLeavesAndDropsTheGoneOnes() {
    val layout = SavedLayout(workspaces = listOf(SavedWorkspace(2, tabs, splits = listOf(split))))
    val kept = layout.keepingTabs { _, tab -> tab != 1 }.workspaces.single()
    assertEquals(listOf(SavedSplit(1, branch(leaf(0), leaf(1)))), kept.splits)
    val alone = layout.keepingTabs { _, tab -> tab == 0 || tab == 3 }.workspaces.single()
    assertTrue(alone.splits.isEmpty())
  }

  @Test
  fun theSnapshotWritesSplitsByTheirTabsPlaces() {
    val tabs = (1..3).map { Tab(TabId(it), TerminalId(it)) }
    val root = Branch(Axis.HORIZONTAL, 0.25f, Leaf(TabId(3)), Leaf(TabId(1)))
    val workspace = Workspace(WorkspaceId(1), tabs, TabId(1), splits = listOf(Split(root, TabId(1))))
    val saved = savedLayout(AppState(workspaces = listOf(workspace), activeWorkspace = workspace.id)) { SavedTab() }.workspaces.single()
    assertEquals(listOf(SavedSplit(0, branch(leaf(2), leaf(0), ratio = 0.25f))), saved.splits)
  }

  @Test
  fun aSavedSplitBecomesATreeOfTheRestoredTabs() {
    val ids = (10..13).map(::TabId)
    assertEquals(
      Split(Branch(Axis.HORIZONTAL, 0.5f, Leaf(ids[0]), Branch(Axis.VERTICAL, 0.3f, Leaf(ids[1]), Leaf(ids[2]))), ids[2]),
      split.toSplit(ids),
    )
  }
}
