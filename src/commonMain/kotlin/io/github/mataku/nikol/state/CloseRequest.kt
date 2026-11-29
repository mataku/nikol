package io.github.mataku.nikol.state

sealed interface CloseRequest {
  data object Ignored : CloseRequest

  data class Ask(val tab: TabId) : CloseRequest

  data class Close(val tab: TabId) : CloseRequest
}

fun AppState.closeRequest(id: TabId?): CloseRequest {
  if (id == null || overlays.pendingClose != null) return CloseRequest.Ignored
  val tab = workspaceOf(id)?.tabs?.first { it.id == id } ?: return CloseRequest.Ignored
  return if (terminals[tab.terminal]?.agent?.isRunning == true) CloseRequest.Ask(id) else CloseRequest.Close(id)
}
