package io.github.mataku.nikol.state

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
