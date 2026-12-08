package io.github.mataku.nikol.app.persist

import io.github.mataku.nikol.app.state.Axis
import io.github.mataku.nikol.app.state.Split
import io.github.mataku.nikol.app.state.SplitNode
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.leaves
import io.github.mataku.nikol.app.state.mapLeaves
import kotlinx.serialization.Serializable

/** A node of a split tab's tree: a pane by its place in [SavedWorkspace.tabs], or a border with the two sides it divides. */
@Serializable
data class SavedNode(
  val tab: Int? = null,
  val axis: String? = null,
  val ratio: Float? = null,
  val first: SavedNode? = null,
  val second: SavedNode? = null,
)

@Serializable
data class SavedSplit(val focused: Int, val tree: SavedNode)

// Places stand in for the tabs as TabIds, so that the tree rules of state/Splits.kt check and change saved trees too.
private fun SavedNode.toNode(depth: Int = 0): SplitNode? {
  if (depth > MAX_SPLIT_DEPTH) return null
  if (tab != null) return SplitNode.Leaf(TabId(tab)).takeIf { tab >= 0 && axis == null && ratio == null && first == null && second == null }
  val axis = when (axis) {
    "horizontal" -> Axis.HORIZONTAL
    "vertical" -> Axis.VERTICAL
    else -> return null
  }
  val ratio = ratio?.takeIf { it > 0f && it < 1f } ?: return null
  return SplitNode.Branch(axis, ratio, first?.toNode(depth + 1) ?: return null, second?.toNode(depth + 1) ?: return null)
}

private fun SplitNode.toSaved(): SavedNode = when (this) {
  is SplitNode.Leaf -> SavedNode(tab = tab.value)
  is SplitNode.Branch -> SavedNode(axis = axis.name.lowercase(), ratio = ratio, first = first.toSaved(), second = second.toSaved())
}

private fun savedSplit(focused: Int, root: SplitNode): SavedSplit? {
  if (root !is SplitNode.Branch) return null
  val panes = root.leaves.map { it.value }
  return SavedSplit(focused.takeIf { it in panes } ?: panes.first(), root.toSaved())
}

/** The splits of [tabs], or none when any is broken; a worker's pane is taken out, since a worker is never a pane. */
fun normalizedSplits(splits: List<SavedSplit>, tabs: List<SavedTab>): List<SavedSplit> {
  val roots = splits.map { split -> split.tree.toNode()?.takeIf { it is SplitNode.Branch } ?: return emptyList() }
  val panes = roots.flatMap { it.leaves }
  if (panes.size != panes.toSet().size || panes.any { it.value !in tabs.indices }) return emptyList()
  return splits.zip(roots).mapNotNull { (split, root) ->
    root.mapLeaves { pane -> pane.takeUnless { tabs[it.value].worker } }?.let { savedSplit(split.focused, it) }
  }
}

/** The split with its panes moved to their new [places], and the panes without one removed. */
fun SavedSplit.moved(places: Map<Int, Int>): SavedSplit? {
  val root = tree.toNode()?.mapLeaves { pane -> places[pane.value]?.let(::TabId) } ?: return null
  return savedSplit(places[focused] ?: -1, root)
}

fun Workspace.savedSplits(): List<SavedSplit> {
  val places = tabs.withIndex().associate { (place, tab) -> tab.id to place }
  return splits.mapNotNull { split ->
    split.root.mapLeaves { pane -> places[pane]?.let(::TabId) }?.let { savedSplit(places[split.focused] ?: -1, it) }
  }
}

/** The split over the restored [tabs], which stand at the places the saved one names. */
fun SavedSplit.toSplit(tabs: List<TabId>): Split? {
  val root = tree.toNode()?.mapLeaves { pane -> tabs.getOrNull(pane.value) } ?: return null
  if (root !is SplitNode.Branch) return null
  val focused = tabs.getOrNull(focused)?.takeIf { it in root.leaves } ?: root.leaves.first()
  return Split(root, focused)
}

const val MAX_SPLIT_DEPTH = 64
