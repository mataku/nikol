package io.github.mataku.nikol.chrome

import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.SplitNode
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.leaves
import io.github.mataku.nikol.state.splitOf

/** The panes of the tab on screen: a tab of one pane is a single leaf. */
data class SplitModel(val root: SplitNode, val focused: TabId, val terminals: Map<TabId, TerminalId>)

fun AppState.splitModel(): SplitModel? {
  val workspace = currentWorkspace ?: return null
  val root = workspace.splitOf(workspace.activeTab)?.root ?: SplitNode.Leaf(workspace.activeTab)
  val panes = root.leaves.toSet()
  return SplitModel(root, workspace.activeTab, workspace.tabs.filter { it.id in panes }.associate { it.id to it.terminal })
}

/** The ratio a border dragged [movedPx] from [start] takes, held where either side would fall under its minimum; null when both minima do not fit. */
fun draggedRatio(start: Float, movedPx: Float, totalPx: Float, minFirstPx: Float, minSecondPx: Float): Float? {
  if (totalPx <= 0f || minFirstPx + minSecondPx >= totalPx) return null
  val px = (start * totalPx + movedPx).coerceIn(minFirstPx, totalPx - minSecondPx)
  return (px / totalPx).takeIf { it > 0f && it < 1f }
}
