package io.github.mataku.nikol.state

fun togglePopup(open: String?, id: String): String? = if (open == id) null else id

// A popup belongs to the tab on screen, so another tab coming on screen takes it away.
fun popupAfter(before: AppState, after: AppState): String? = after.overlays.popupMod?.takeIf { before.active == after.active }
