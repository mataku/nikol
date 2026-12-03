package io.github.mataku.nikol.state

import io.github.mataku.nikol.vt.FindCount

/** The find bar over [terminal]; [focusRequest] goes up each time the bar is asked to take focus again. */
data class FindBar(val terminal: TerminalId, val query: String = "", val count: FindCount = FindCount.NONE, val focusRequest: Int = 0)

// A search belongs to the terminal on screen, as a popup does, so another one coming on screen ends it.
fun findAfter(before: AppState, after: AppState): FindBar? = after.overlays.find?.takeIf { before.active == after.active && it.terminal == after.active }
