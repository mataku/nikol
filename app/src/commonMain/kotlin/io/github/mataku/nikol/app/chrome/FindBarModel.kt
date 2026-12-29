package io.github.mataku.nikol.app.chrome

import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.terminal.runtime.engine.FindCount

/** What the find bar shows; [overWorker] is true when it searches the worker shown over its caller's tab. */
data class FindBarModel(val query: String, val label: String, val focusRequest: Int, val overWorker: Boolean)

fun findBarModel(state: AppState): FindBarModel? {
  val find = state.overlays.find ?: return null
  return FindBarModel(find.query, findLabel(find.query, find.count), find.focusRequest, overWorker = state.shownWorkerTab?.terminal == find.terminal)
}

// The total grows while the search runs, so a + marks it as not final.
internal fun findLabel(query: String, count: FindCount): String {
  val more = if (count.searching) "+" else ""
  return when {
    query.isEmpty() -> ""
    count.total == 0 -> if (count.searching) "Searching…" else "No results"
    else -> "${count.selected?.let { it + 1 } ?: "–"} / ${count.total}$more"
  }
}
