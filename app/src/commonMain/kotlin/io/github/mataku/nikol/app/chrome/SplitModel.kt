package io.github.mataku.nikol.app.chrome

import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.SplitNode
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.leaves
import io.github.mataku.nikol.app.state.runningAgent
import io.github.mataku.nikol.app.state.splitOf
import io.github.mataku.nikol.app.terminal.singleLine

/** The panes of the tab on screen: a tab of one pane is a single leaf. */
data class SplitModel(val root: SplitNode, val focused: TabId, val terminals: Map<TabId, TerminalId>, val headers: Map<TabId, PaneHeaderModel> = emptyMap())

/** The bar over a pane: the agent running in it, the repository or folder it is in, and the branch checked out there. */
data class PaneHeaderModel(val agent: String? = null, val place: String? = null, val branch: String? = null)

fun AppState.splitModel(): SplitModel? {
  val workspace = currentWorkspace ?: return null
  val root = workspace.splitOf(workspace.activeTab)?.root ?: SplitNode.Leaf(workspace.activeTab)
  val panes = root.leaves.toSet()
  val shown = workspace.tabs.filter { it.id in panes }
  return SplitModel(root, workspace.activeTab, shown.associate { it.id to it.terminal }, shown.associate { it.id to paneHeader(terminals[it.terminal]) })
}

private fun paneHeader(info: TerminalInfo?): PaneHeaderModel {
  val place = info?.place
  return PaneHeaderModel(info?.runningAgent?.id, place?.name?.let { singleLine(it, MAX_PLACE_LENGTH) }, place?.branch?.let { singleLine(it, MAX_PLACE_LENGTH) })
}

/**
 * The widths a header gives its place and its branch within [available]: the place gives way first, down to [placeMinimum], so that the branch stays whole as long as it can.
 */
fun headerTextWidths(available: Int, place: Int, branch: Int, placeMinimum: Int): Pair<Int, Int> {
  if (place + branch <= available) return place to branch
  val placeShown = maxOf(minOf(place, placeMinimum), available - branch).coerceAtMost(minOf(place, available)).coerceAtLeast(0)
  return placeShown to (available - placeShown).coerceIn(0, branch)
}

/** The ratio a border dragged [movedPx] from [start] takes, held where either side would fall under its minimum; null when both minima do not fit. */
fun draggedRatio(start: Float, movedPx: Float, totalPx: Float, minFirstPx: Float, minSecondPx: Float): Float? {
  if (totalPx <= 0f || minFirstPx + minSecondPx >= totalPx) return null
  val px = (start * totalPx + movedPx).coerceIn(minFirstPx, totalPx - minSecondPx)
  return (px / totalPx).takeIf { it > 0f && it < 1f }
}

private const val MAX_PLACE_LENGTH = 200
