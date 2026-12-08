package io.github.mataku.nikol.app.persist

import io.github.mataku.nikol.app.state.KeptTerminals

/** How each saved tab comes back, by its place in the layout, and the running kept terminals no tab comes back to. */
data class KeptTabs(val reattach: Set<Pair<Int, Int>>, val ended: Set<Pair<Int, Int>>, val discard: Set<String>, val shell: Set<Pair<Int, Int>> = emptySet()) {
  fun outcome(workspace: Int, tab: Int): TabReturn = when (workspace to tab) {
    in reattach -> TabReturn.REATTACH
    in ended -> TabReturn.ENDED
    in shell -> TabReturn.SHELL
    else -> TabReturn.RESTORE
  }
}

enum class TabReturn {
  /** Its program kept running: the tab connects to it and types nothing. */
  REATTACH,

  /** Its program ended while nikol was closed: the tab goes, as it would have at the exit. */
  ENDED,

  /** Kept in a server nikol cannot use now: the tab starts a new shell and resumes nothing, since its agent may still run there. */
  SHELL,

  /** Not kept: the tab starts a new shell, and resumes its agent as after any restart. */
  RESTORE,
}

// A worker connects again only with the agent that started it: without that agent nothing would answer for it, and a worker outlives its caller in no other case.
// A kept terminal that no saved tab names is ended rather than opened as a new tab, since it might be a worker whose run is lost.
fun SavedLayout.keptTabs(kept: KeptTerminals): KeptTabs {
  if (!kept.reachable) {
    val shell = workspaces.flatMapIndexed { w, workspace -> workspace.tabs.indices.filter { workspace.tabs[it].live != null }.map { w to it } }.toSet()
    return KeptTabs(emptySet(), emptySet(), emptySet(), shell)
  }
  val reattach = HashSet<Pair<Int, Int>>()
  val ended = HashSet<Pair<Int, Int>>()
  workspaces.forEachIndexed { w, workspace ->
    workspace.tabs.forEachIndexed { index, tab ->
      when (tab.live) {
        null -> Unit
        in kept.running -> {
          val caller = tab.run?.callerTab?.takeIf { it != index }?.let { workspace.tabs.getOrNull(it) }
          val callerKept = caller != null && !caller.worker && caller.live in kept.running
          if (!tab.worker || callerKept) reattach += w to index else ended += w to index
        }

        in kept.ended -> ended += w to index
      }
    }
  }
  val named = reattach.mapNotNullTo(HashSet()) { (w, index) -> workspaces[w].tabs[index].live }
  return KeptTabs(reattach, ended, kept.running - named)
}
