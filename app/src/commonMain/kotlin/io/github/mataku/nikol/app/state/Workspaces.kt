package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.agent.AgentMark
import io.github.mataku.nikol.app.delegation.AgentRun
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.app.delegation.idle
import io.github.mataku.nikol.app.delegation.lastActive

fun <T> stepped(ids: List<T>, active: T?, by: Int): T? {
  if (ids.isEmpty()) return null
  val at = ids.indexOf(active)
  return ids[(at + by).mod(ids.size)]
}

/**
 * Another tab whose agent waits for the user: one that asks for input or failed before one that finished, and among equals the
 * first after the tab taking input, across workspaces in the order shown and around to the start.
 * Seeing a tab clears its unread marks, so running this again moves on; a blocked tab stays until it is answered.
 */
fun AppState.nextWaitingTab(): TabId? {
  val tabs = orderedWorkspaces().flatMap { it.tabs }
  val at = tabs.indexOfFirst { it.terminal == active }
  return (1 until tabs.size + if (at < 0) 1 else 0).map { tabs[(at + it).mod(tabs.size)] }
    .mapNotNull { tab -> terminals[tab.terminal]?.agent?.waiting?.let { tab to urgencyOf(it) } }
    .minByOrNull { it.second }?.first?.id
}

// A failure needs the user as much as a question does; a finished agent can wait.
private fun urgencyOf(mark: AgentMark): Int = if (mark == AgentMark.IDLE_UNREAD) 1 else 0

fun <T> activeAfterRemoving(ids: List<T>, active: T?, removed: T): T? {
  if (active != removed) return active
  val at = ids.indexOf(removed)
  val rest = ids - removed
  return rest.getOrNull(at.coerceAtMost(rest.size - 1))
}

/** The workspace with the user's new [tab] after the one on screen, as the tab updated last. */
fun Workspace.withTab(tab: Tab): Workspace {
  val panes = panesOf(activeTab)
  val at = tabs.indexOfLast { it.id in panes } + 1
  return copy(tabs = tabs.take(at) + tab.copy(updateRank = nextTabRank()) + tabs.drop(at), activeTab = tab.id)
}

fun Workspace.withTabAfter(tab: Tab, after: TabId): Workspace {
  val at = tabs.indexOfFirst { it.id == after } + 1
  return copy(tabs = tabs.take(at) + tab + tabs.drop(at))
}

fun Workspace.withoutTab(tab: TabId): Workspace? {
  if (tabs.none { it.id == tab }) return this
  val split = splitOf(tab)
  val active = if (split != null && activeTab == tab) focusAfterRemoving(split.root, tab) else activeAfterRemoving(tabs.map { it.id }, activeTab, tab)
  val splits = if (split == null) splits else splits.mapNotNull { if (it == split) it.without(tab) else it }
  return copy(tabs = tabs.filter { it.id != tab }, activeTab = active ?: return null, splits = splits)
}

fun AppState.withoutTab(id: TabId): AppState {
  val workspace = workspaceOf(id) ?: return this
  val rest = workspace.withoutTab(id)?.let { rest ->
    if (rest.activeTab == workspace.activeTab || workspace.splitOf(id) != null) rest else
      activeAfterRemoving(barItems(workspace).map { it.focused }, workspace.activeTab, id)?.let(rest::focusing) ?: rest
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
  activeWorkspace = activeAfterRemoving(orderedWorkspaces().map { it.id }, activeWorkspace, workspace.id),
  overlays = overlays.copy(
    pendingClose = overlays.pendingClose?.takeIf { pending -> workspace.tabs.none { it.id == pending.tab } },
  ),
  notices = notices.filterNot { notice -> workspace.tabs.any { it.id == notice.tab } },
)

fun AppState.afterExit(id: TerminalId): AppState {
  if (id !in terminals) return this
  val gone = copy(terminals = terminals - id, overlays = overlays.copy(pendingPaste = overlays.pendingPaste?.takeIf { it.id != id }))
  val tab = tabOf(id) ?: return gone
  return gone.withoutTab(tab)
}

/** The open tabs of the workers that the agent in tab [caller] started, found while [caller] is still open. */
fun AppState.workersOf(caller: TabId): List<Tab> = workers[caller].orEmpty().map { Tab(it.tab, it.terminal) }

fun AppState.hasTab(id: TabId): Boolean = workspaceOf(id) != null

fun AppState.idleWorkersOf(caller: TabId): List<RunId> = workers[caller].orEmpty().filter { it.idle }.map { it.id }

// The ones that worked longest ago go first: a caller reuses the worker that just gave its report, which still has the code in mind.
fun AppState.idleWorkersOverLimit(caller: TabId, limit: Int?): List<RunId> {
  if (limit == null) return emptyList()
  val idle = workers[caller].orEmpty().filter { it.idle }
  return idle.sortedWith(compareByDescending<AgentRun> { it.lastActive }.thenByDescending { it.id.value }).drop(limit.coerceAtLeast(1)).map { it.id }
}

fun AppState.withoutTabs(tabs: List<Tab>): AppState = tabs.fold(this) { state, tab -> state.withoutTab(tab.id) }

fun AppState.tabOf(terminal: TerminalId): TabId? = workspaces.firstNotNullOfOrNull { workspace -> workspace.tabs.firstOrNull { it.terminal == terminal } }?.id
