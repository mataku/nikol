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
