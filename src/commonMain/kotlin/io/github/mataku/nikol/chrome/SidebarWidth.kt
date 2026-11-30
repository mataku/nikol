package io.github.mataku.nikol.chrome

const val SIDEBAR_MIN_WIDTH = 180
const val SIDEBAR_MAX_WIDTH = 400
const val SIDEBAR_DEFAULT_WIDTH = 240
const val TERMINAL_MIN_WIDTH = 320

/** [wanted] in dp, kept between the sidebar's limits. */
fun sidebarWidth(wanted: Int): Int = wanted.coerceIn(SIDEBAR_MIN_WIDTH, SIDEBAR_MAX_WIDTH)

/** The width drawn in a [window] of that many dp: narrower when needed to leave the terminal its minimum, but never under the sidebar's. */
fun sidebarWidth(wanted: Int, window: Int): Int = sidebarWidth(wanted).coerceAtMost(window - TERMINAL_MIN_WIDTH).coerceAtLeast(SIDEBAR_MIN_WIDTH)
