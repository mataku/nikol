package io.github.mataku.nikol.app.chrome

import io.github.mataku.nikol.lens.core.SIDE_WIDTHS

val SIDEBAR_WIDTHS = 180..400
const val SIDEBAR_DEFAULT_WIDTH = 240
val PANEL_LENS_WIDTHS = 200..480
const val PANEL_LENS_DEFAULT_WIDTH = 280
val SIDE_LENS_WIDTHS = SIDE_WIDTHS
const val TERMINAL_MIN_WIDTH = 320

/** A pane beside the terminal: the width it asks for in dp and the limits it is kept within. */
data class Pane(val wanted: Int, val limits: IntRange)

fun sidebarWidth(wanted: Int): Int = wanted.coerceIn(SIDEBAR_WIDTHS)

/**
 * The widths drawn for [panes], in their order from left to right, in a [window] that many dp wide.
 * When the window leaves the terminal under its minimum, the rightmost panes give way first, but none goes under its own minimum.
 */
fun fitPanes(panes: List<Pane>, window: Int?): List<Int> {
  val widths = panes.map { it.wanted.coerceIn(it.limits) }.toMutableList()
  if (window == null) return widths
  var over = widths.sum() + TERMINAL_MIN_WIDTH - window
  for (i in widths.indices.reversed()) {
    if (over <= 0) break
    val cut = minOf(over, widths[i] - panes[i].limits.first)
    widths[i] -= cut
    over -= cut
  }
  return widths
}

/** The width a pane is dragged to: within its [limits], and leaving the terminal its minimum beside [others] dp of other panes. */
fun draggedWidth(wanted: Int, limits: IntRange, window: Int?, others: Int): Int {
  val kept = wanted.coerceIn(limits)
  if (window == null) return kept
  return kept.coerceAtMost(window - others - TERMINAL_MIN_WIDTH).coerceAtLeast(limits.first)
}

/** The widths the sidebar, the side lens and the panel lens ask for; null for a pane not on screen. */
data class PaneWants(val sidebar: Int?, val side: Int?, val panel: Int?)

/** The widths drawn, 0 for a pane not on screen. */
data class PaneSizes(val sidebar: Int, val side: Int, val panel: Int)

fun PaneWants.sizes(window: Int?): PaneSizes {
  val panes = listOfNotNull(sidebar?.let { Pane(it, SIDEBAR_WIDTHS) }, side?.let { Pane(it, SIDE_LENS_WIDTHS) }, panel?.let { Pane(it, PANEL_LENS_WIDTHS) })
  val widths = fitPanes(panes, window).iterator()
  return PaneSizes(if (sidebar != null) widths.next() else 0, if (side != null) widths.next() else 0, if (panel != null) widths.next() else 0)
}
