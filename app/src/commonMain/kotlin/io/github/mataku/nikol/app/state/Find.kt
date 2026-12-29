package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.terminal.runtime.engine.FindCount

/** The find bar over [terminal]; [focusRequest] goes up each time the bar is asked to take focus again. */
data class FindBar(val terminal: TerminalId, val query: String = "", val count: FindCount = FindCount.NONE, val focusRequest: Int = 0)

// A search belongs to the terminal on screen, as a popup does, so another one coming on screen ends it.
fun findAfter(before: AppState, after: AppState): FindBar? = after.overlays.find?.takeIf { before.active == after.active && it.terminal == after.active }

// The bar takes focus only when asked, and the terminal under it does not take it while the bar is open, so without asking again the
// keyboard would reach nothing once a popup or a lens's field that held it goes.
fun findRefocused(before: AppState, after: AppState): Boolean {
  val find = after.overlays.find ?: return false
  return find.terminal == before.overlays.find?.terminal && holdsKeyboard(before.overlays) && !holdsKeyboard(after.overlays)
}

private fun holdsKeyboard(overlays: Overlays): Boolean = overlays.floating != null || overlays.lensFieldFocused
