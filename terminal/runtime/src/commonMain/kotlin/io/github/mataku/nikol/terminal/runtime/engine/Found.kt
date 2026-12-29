package io.github.mataku.nikol.terminal.runtime.engine

/** How far a search has got: [selected] counts from the newest match, from 0, and [searching] is true until the search has caught up with the terminal. */
data class FindCount(val total: Int, val selected: Int?, val searching: Boolean) {
  companion object {
    val NONE = FindCount(0, null, false)
  }
}

/** A cell of the viewport. */
data class GridCell(val col: Int, val row: Int)

/** A match on screen, from [start] to [end] with both included, running the way text flows. */
data class FoundRange(val start: GridCell, val end: GridCell)

/** A search's state as of one frame: its count, the matches on screen, and the selected one when it is on screen. */
data class Found(val count: FindCount, val matches: List<FoundRange>, val selected: FoundRange?)
