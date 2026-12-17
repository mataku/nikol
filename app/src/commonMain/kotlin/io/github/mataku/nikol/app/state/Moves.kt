package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.settings.core.WorkspaceOrder

/** The state with workspace [id] right before [before], or at the end without one; unchanged in the recent order, which only typing changes. */
fun AppState.withWorkspaceMoved(id: WorkspaceId, before: WorkspaceId?): AppState {
  if (settings.workspaceOrder == WorkspaceOrder.RECENT) return this
  val moved = workspaces.movedBefore({ it.id == id }, before?.let { target -> workspaces.firstOrNull { it.id == target } ?: return this }) ?: return this
  return if (moved == workspaces) this else copy(workspaces = moved)
}

/**
 * The state with the tab bar item that holds [id] right before the one that holds [before], or at the end of its workspace without one.
 * The item moves with every pane of its split and the workers they started, which the bar does not show, so that they stay together in the order the sidebar's agents follow.
 */
fun AppState.withTabMoved(id: TabId, before: TabId?): AppState {
  if (id in workerTabs || before in workerTabs) return this
  val workspace = workspaceOf(id) ?: return this
  val moving = barItemTabs(workspace, id)
  val anchor = before?.let { target ->
    if (workspace.tabs.none { it.id == target }) return this
    val item = barItemTabs(workspace, target)
    if (item.any { it in moving }) return this
    workspace.tabs.first { it.id in item }
  }
  val moved = workspace.tabs.movedBefore({ it.id in moving }, anchor) ?: return this
  if (moved == workspace.tabs) return this
  return copy(workspaces = workspaces.map { if (it.id == workspace.id) it.copy(tabs = moved) else it })
}

private fun AppState.barItemTabs(workspace: Workspace, tab: TabId): Set<TabId> {
  val panes = workspace.panesOf(tab)
  return panes.toHashSet().apply { panes.forEach { pane -> workers[pane].orEmpty().mapTo(this) { it.tab } } }
}

/** The items [moving] picks, in their own order, right before [before] among the rest, or after them all without it; null when it picks none or picks [before]. */
private fun <T> List<T>.movedBefore(moving: (T) -> Boolean, before: T?): List<T>? {
  if (none(moving) || (before != null && moving(before))) return null
  val (block, rest) = partition(moving)
  val at = if (before == null) rest.size else rest.indexOf(before)
  return rest.take(at) + block + rest.drop(at)
}
