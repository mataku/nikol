package io.github.mataku.nikol.app.state

sealed interface CloseRequest {
  data object Ignored : CloseRequest

  data class Ask(val tab: TabId, val wholeTab: Boolean = false) : CloseRequest

  data class Close(val tab: TabId, val wholeTab: Boolean = false) : CloseRequest
}

fun AppState.closeRequest(id: TabId?): CloseRequest {
  if (id == null || overlays.pendingClose != null) return CloseRequest.Ignored
  val tab = workspaceOf(id)?.tabs?.first { it.id == id } ?: return CloseRequest.Ignored
  val running = (listOf(tab) + workersOf(id)).any { terminals[it.terminal]?.agent?.isRunning == true }
  return if (running) CloseRequest.Ask(id) else CloseRequest.Close(id)
}

/** Every pane of [id]'s tab goes; it asks, for the first pane that would ask alone, when any would. */
fun AppState.closeWholeTabRequest(id: TabId?): CloseRequest {
  if (id == null || overlays.pendingClose != null) return CloseRequest.Ignored
  val workspace = workspaceOf(id) ?: return CloseRequest.Ignored
  val panes = workspace.panesOf(id)
  val asking = panes.firstOrNull { closeRequest(it) is CloseRequest.Ask }
  return if (asking != null) CloseRequest.Ask(asking, wholeTab = true) else CloseRequest.Close(id, wholeTab = true)
}

/** What closing [id] ends: the panes that run an agent themselves or through their workers, and those workers; [wholeTab] counts every pane of the tab. */
data class ClosingAgents(val panes: Int, val workers: Int)

fun AppState.closingAgents(id: TabId, wholeTab: Boolean): ClosingAgents {
  val workspace = workspaceOf(id) ?: return ClosingAgents(0, 0)
  val panes = if (wholeTab) workspace.panesOf(id) else listOf(id)
  val tabs = workspace.tabs.associateBy { it.id }
  val running = panes.count { pane -> (listOfNotNull(tabs[pane]) + workersOf(pane)).any { terminals[it.terminal]?.agent?.isRunning == true } }
  return ClosingAgents(running, panes.sumOf { workersOf(it).size })
}

/**
 * What the confirmation for [PendingClose] asks about: [pane] when one pane of a split tab closes, [otherPanes] the panes that close with it,
 * [agentPanes] how many of the closing panes run an agent, and [workers] the workers of all of them.
 */
data class CloseAsk(val tab: TabId, val tabName: String, val workers: Int, val pane: Boolean, val otherPanes: Int, val agentPanes: Int)

/** Null when the tab is gone. */
fun AppState.closeAsk(pending: PendingClose): CloseAsk? {
  val workspace = workspaceOf(pending.tab) ?: return null
  val tab = workspace.tabs.firstOrNull { it.id == pending.tab } ?: return null
  val panes = workspace.panesOf(tab.id).size
  val closing = closingAgents(tab.id, pending.wholeTab)
  return CloseAsk(
    tab.id,
    tabName(workspace, tab),
    closing.workers,
    pane = panes > 1 && !pending.wholeTab,
    otherPanes = if (pending.wholeTab) panes - 1 else 0,
    agentPanes = closing.panes,
  )
}
