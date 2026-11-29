package io.github.mataku.nikol.state

fun <T> stepped(ids: List<T>, active: T?, by: Int): T? {
  if (ids.isEmpty()) return null
  val at = ids.indexOf(active)
  return ids[(at + by).mod(ids.size)]
}

fun <T> activeAfterRemoving(ids: List<T>, active: T?, removed: T): T? {
  if (active != removed) return active
  val at = ids.indexOf(removed)
  val rest = ids - removed
  return rest.getOrNull(at.coerceAtMost(rest.size - 1))
}

fun Workspace.withTab(tab: Tab): Workspace {
  val at = tabs.indexOfFirst { it.id == activeTab } + 1
  return copy(tabs = tabs.take(at) + tab + tabs.drop(at), activeTab = tab.id)
}

fun Workspace.withTabAfter(tab: Tab, after: TabId): Workspace {
  val at = tabs.indexOfFirst { it.id == after } + 1
  return copy(tabs = tabs.take(at) + tab + tabs.drop(at))
}

fun Workspace.withoutTab(tab: TabId): Workspace? {
  if (tabs.none { it.id == tab }) return this
  val ids = tabs.map { it.id }
  val active = activeAfterRemoving(ids, activeTab, tab) ?: return null
  return copy(tabs = tabs.filter { it.id != tab }, activeTab = active)
}

fun AppState.withoutTab(id: TabId): AppState {
  val workspace = workspaceOf(id) ?: return this
  val rest = workspace.withoutTab(id)?.let { rest ->
    if (rest.activeTab == workspace.activeTab) rest else rest.copy(activeTab = activeAfterRemoving(barTabs(workspace).map { it.id }, workspace.activeTab, id) ?: rest.activeTab)
  }
  val removed = if (rest == null) withoutWorkspace(workspace) else copy(workspaces = workspaces.map { if (it.id == rest.id) rest else it })
  return removed.copy(
    overlays = removed.overlays.copy(pendingClose = removed.overlays.pendingClose?.takeIf { it.tab != id }),
    shownWorker = removed.shownWorker?.takeIf { it != id },
    notices = removed.notices.filterNot { it.tab == id },
  )
}

fun AppState.withoutWorkspace(workspace: Workspace): AppState = copy(
  workspaces = workspaces - workspace,
  activeWorkspace = activeAfterRemoving(workspaces.map { it.id }, activeWorkspace, workspace.id),
  overlays = overlays.copy(pendingClose = overlays.pendingClose?.takeIf { pending -> workspace.tabs.none { it.id == pending.tab } }),
  notices = notices.filterNot { notice -> workspace.tabs.any { it.id == notice.tab } },
)

fun AppState.afterExit(id: TerminalId): AppState {
  if (id !in terminals) return this
  val gone = copy(terminals = terminals - id, overlays = overlays.copy(pendingPaste = overlays.pendingPaste?.takeIf { it.id != id }))
  val tab = workspaces.firstNotNullOfOrNull { workspace -> workspace.tabs.firstOrNull { it.terminal == id } } ?: return gone
  return gone.withoutTab(tab.id)
}
