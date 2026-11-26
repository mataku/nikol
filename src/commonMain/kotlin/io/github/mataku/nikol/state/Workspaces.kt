package io.github.mataku.nikol.state

fun stepped(workspaces: List<Workspace>, active: WorkspaceId?, by: Int): WorkspaceId? {
  if (workspaces.isEmpty()) return null
  val at = workspaces.indexOfFirst { it.id == active }
  return workspaces[(at + by).mod(workspaces.size)].id
}

fun activeAfterRemoving(workspaces: List<Workspace>, active: WorkspaceId?, removed: Workspace): WorkspaceId? {
  if (active != removed.id) return active
  val at = workspaces.indexOf(removed)
  val rest = workspaces - removed
  return rest.getOrNull(at.coerceAtMost(rest.size - 1))?.id
}
