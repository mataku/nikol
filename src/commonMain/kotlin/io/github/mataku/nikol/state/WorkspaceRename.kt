package io.github.mataku.nikol.state

import io.github.mataku.nikol.terminal.visibleText

const val WORKSPACE_NAME_LIMIT = 100

fun workspaceNameInput(text: String): String? {
  val line = visibleText(text).map { if (it.isISOControl()) ' ' else it }.joinToString("").trim()
  if (line.isEmpty()) return null
  if (line.length <= WORKSPACE_NAME_LIMIT) return line
  val cut = line.take(WORKSPACE_NAME_LIMIT)
  return (if (cut.last().isHighSurrogate()) cut.dropLast(1) else cut).trimEnd()
}

// Typing back the name already shown must not pin it: the workspace would stop following its first tab's directory.
fun AppState.withWorkspaceRenamed(id: WorkspaceId, text: String): AppState {
  val workspace = workspaces.firstOrNull { it.id == id } ?: return this
  val typed = workspaceNameInput(text)
  val name = if (workspace.name == null && typed == automaticWorkspaceName(workspace)) null else typed
  val renamed = workspace.copy(name = name)
  return copy(
    workspaces = workspaces.map { if (it.id == id) renamed else it },
    overlays = overlays.copy(renamingWorkspace = overlays.renamingWorkspace?.takeIf { it != id }),
  )
}
