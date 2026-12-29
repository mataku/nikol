package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.terminal.runtime.GridSize

/** [HORIZONTAL] puts the two sides left and right of each other, [VERTICAL] one above the other. */
enum class Axis { HORIZONTAL, VERTICAL }

enum class Direction { LEFT, RIGHT, UP, DOWN }

enum class SplitSide { FIRST, SECOND }

/** The panes of a tab: each leaf is a [Tab], so that agents, workers and notices stay per pane. */
sealed interface SplitNode {
  data class Leaf(val tab: TabId) : SplitNode

  /** [ratio] is the share of [first], left of or above [second]. */
  data class Branch(val axis: Axis, val ratio: Float, val first: SplitNode, val second: SplitNode) : SplitNode {
    init {
      require(ratio > 0f && ratio < 1f) { "ratio $ratio is not between 0 and 1" }
    }
  }
}

/** A pane's place in its tab, from 0 to 1 on both axes. */
data class SplitRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

val SplitNode.leaves: List<TabId>
  get() = when (this) {
    is SplitNode.Leaf -> listOf(tab)
    is SplitNode.Branch -> first.leaves + second.leaves
  }

private val SplitNode.firstLeaf: TabId
  get() = when (this) {
    is SplitNode.Leaf -> tab
    is SplitNode.Branch -> first.firstLeaf
  }

private val SplitNode.lastLeaf: TabId
  get() = when (this) {
    is SplitNode.Leaf -> tab
    is SplitNode.Branch -> second.lastLeaf
  }

fun split(root: SplitNode, target: TabId, axis: Axis, new: TabId): SplitNode = when (root) {
  is SplitNode.Leaf -> if (root.tab == target) SplitNode.Branch(axis, HALF, root, SplitNode.Leaf(new)) else root
  is SplitNode.Branch -> root.copy(first = split(root.first, target, axis, new), second = split(root.second, target, axis, new))
}

fun removed(root: SplitNode, tab: TabId): SplitNode? = when (root) {
  is SplitNode.Leaf -> root.takeIf { it.tab != tab }
  is SplitNode.Branch -> {
    val first = removed(root.first, tab)
    val second = removed(root.second, tab)
    when {
      first == null -> second
      second == null -> first
      else -> root.copy(first = first, second = second)
    }
  }
}

/** The pane that touched [tab] along the border that goes with it. */
fun focusAfterRemoving(root: SplitNode, tab: TabId): TabId? = when (root) {
  is SplitNode.Leaf -> null
  is SplitNode.Branch -> when {
    root.first == SplitNode.Leaf(tab) -> root.second.firstLeaf
    root.second == SplitNode.Leaf(tab) -> root.first.lastLeaf
    else -> focusAfterRemoving(root.first, tab) ?: focusAfterRemoving(root.second, tab)
  }
}

fun SplitNode.rects(): Map<TabId, SplitRect> = buildMap { collectRects(this@rects, SplitRect(0f, 0f, 1f, 1f), this) }

private fun collectRects(node: SplitNode, rect: SplitRect, into: MutableMap<TabId, SplitRect>) {
  when (node) {
    is SplitNode.Leaf -> into[node.tab] = rect
    is SplitNode.Branch -> {
      val (first, second) = rect.divided(node.axis, node.ratio)
      collectRects(node.first, first, into)
      collectRects(node.second, second, into)
    }
  }
}

fun SplitRect.divided(axis: Axis, ratio: Float): Pair<SplitRect, SplitRect> = when (axis) {
  Axis.HORIZONTAL -> {
    val at = left + (right - left) * ratio
    copy(right = at) to copy(left = at)
  }
  Axis.VERTICAL -> {
    val at = top + (bottom - top) * ratio
    copy(bottom = at) to copy(top = at)
  }
}

/** The pane across [from]'s edge in [direction] whose span holds [from]'s centre; a centre on a border goes to the pane after it. */
fun neighbor(root: SplitNode, from: TabId, direction: Direction): TabId? {
  val rects = root.rects()
  val origin = rects[from] ?: return null
  val (edge, centre) = when (direction) {
    Direction.LEFT -> origin.left to (origin.top + origin.bottom) / 2
    Direction.RIGHT -> origin.right to (origin.top + origin.bottom) / 2
    Direction.UP -> origin.top to (origin.left + origin.right) / 2
    Direction.DOWN -> origin.bottom to (origin.left + origin.right) / 2
  }
  return rects.entries.firstOrNull { (tab, rect) ->
    val (near, start, end) = when (direction) {
      Direction.LEFT -> Triple(rect.right, rect.top, rect.bottom)
      Direction.RIGHT -> Triple(rect.left, rect.top, rect.bottom)
      Direction.UP -> Triple(rect.bottom, rect.left, rect.right)
      Direction.DOWN -> Triple(rect.top, rect.left, rect.right)
    }
    tab != from && near.closeTo(edge) && (centre > start || centre.closeTo(start)) && centre < end && !centre.closeTo(end)
  }?.key
}

private fun Float.closeTo(other: Float): Boolean = kotlin.math.abs(this - other) < EPSILON

fun resized(root: SplitNode, path: List<SplitSide>, ratio: Float): SplitNode {
  if (root !is SplitNode.Branch) return root
  if (path.isEmpty()) return if (ratio > 0f && ratio < 1f) root.copy(ratio = ratio) else root
  return when (path.first()) {
    SplitSide.FIRST -> root.copy(first = resized(root.first, path.drop(1), ratio))
    SplitSide.SECOND -> root.copy(second = resized(root.second, path.drop(1), ratio))
  }
}

/** Panes split one after another the same way get the same width (or height). */
fun equalized(root: SplitNode): SplitNode = when (root) {
  is SplitNode.Leaf -> root
  is SplitNode.Branch -> {
    val first = root.first.slots(root.axis)
    val second = root.second.slots(root.axis)
    root.copy(ratio = first.toFloat() / (first + second), first = equalized(root.first), second = equalized(root.second))
  }
}

private fun SplitNode.slots(axis: Axis): Int = if (this is SplitNode.Branch && this.axis == axis) first.slots(axis) + second.slots(axis) else 1

/** The divider is a line that takes no cell, so each half gets half of [size]. */
fun canSplit(size: GridSize, axis: Axis, minimum: GridSize): Boolean = when (axis) {
  Axis.HORIZONTAL -> size.cols / 2 >= minimum.cols && size.rows >= minimum.rows
  Axis.VERTICAL -> size.rows / 2 >= minimum.rows && size.cols >= minimum.cols
}

val MINIMUM_PANE: GridSize = GridSize(20, 5)

private const val HALF = 0.5f
private const val EPSILON = 0.0001f

/** One item of the tab bar: a tab of one pane, or a split tab shown once where its first pane sits. */
data class BarItem(val focused: TabId, val panes: List<TabId>)

fun Workspace.splitOf(tab: TabId): Split? = splits.firstOrNull { tab in it.root.leaves }

fun Workspace.panesOf(tab: TabId): List<TabId> = splitOf(tab)?.root?.leaves ?: listOf(tab)

fun AppState.barItems(workspace: Workspace): List<BarItem> {
  val splitOf = workspace.splits.flatMap { split -> split.root.leaves.map { it to split } }.toMap()
  val seen = HashSet<Split>()
  return barTabs(workspace).mapNotNull { tab ->
    when (val split = splitOf[tab.id]) {
      null -> BarItem(tab.id, listOf(tab.id))
      else -> if (seen.add(split)) BarItem(split.focused, split.root.leaves) else null
    }
  }
}

/** The panes on screen: every pane of the tab on screen. */
val AppState.shownPanes: List<TabId>
  get() = currentWorkspace?.let { it.panesOf(it.activeTab) }.orEmpty()

fun Workspace.focusing(tab: TabId): Workspace =
  copy(activeTab = tab, splits = splits.map { if (tab in it.root.leaves) it.copy(focused = tab) else it })

fun Workspace.withPane(target: TabId, axis: Axis, pane: Tab): Workspace {
  val at = tabs.indexOfFirst { it.id == target } + 1
  val existing = splitOf(target)
  val root = split(existing?.root ?: SplitNode.Leaf(target), target, axis, pane.id)
  val splits = if (existing == null) splits + Split(root, pane.id) else splits.map { if (it == existing) Split(root, pane.id) else it }
  return copy(tabs = tabs.take(at) + pane.copy(updateRank = nextTabRank()) + tabs.drop(at), activeTab = pane.id, splits = splits)
}

/** The split of [tab] after [tab] goes, with its focus moved to the pane that touched it; null when one pane is left. */
internal fun Split.without(tab: TabId): Split? {
  val root = removed(root, tab)?.takeIf { it is SplitNode.Branch } ?: return null
  return Split(root, if (focused == tab) focusAfterRemoving(this.root, tab) ?: root.leaves.first() else focused)
}

/** The tree with each pane replaced by [change]'s answer, and the panes it answers null for removed as [removed] does. */
fun SplitNode.mapLeaves(change: (TabId) -> TabId?): SplitNode? = when (this) {
  is SplitNode.Leaf -> change(tab)?.let { SplitNode.Leaf(it) }
  is SplitNode.Branch -> {
    val first = first.mapLeaves(change)
    val second = second.mapLeaves(change)
    when {
      first == null -> second
      second == null -> first
      else -> copy(first = first, second = second)
    }
  }
}

fun Workspace.withSplitRoot(tab: TabId, change: (SplitNode) -> SplitNode): Workspace {
  val split = splitOf(tab) ?: return this
  return copy(splits = splits.map { if (it == split) it.copy(root = change(it.root)) else it })
}
