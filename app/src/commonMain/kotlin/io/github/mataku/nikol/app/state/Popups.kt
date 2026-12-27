package io.github.mataku.nikol.app.state

fun togglePopup(open: String?, id: String): String? = if (open == id) null else id

/** What is open once [id] closes: nothing when it was open, and what was open otherwise. */
fun closePopup(open: String?, id: String): String? = if (open == id) null else open

/** [floating] opened in place of what was open, or closed when it was what was open. */
fun toggleFloating(open: Floating?, floating: Floating): Floating? = if (open == floating) null else floating

/** What stays open after closing what [matches]: something else that opened since stays. */
inline fun closeFloating(open: Floating?, matches: (Floating) -> Boolean): Floating? = open?.takeUnless(matches)

// A popup and an action's question belong to the tab on screen, so another tab coming on screen takes them away; the shortcut list and the new tab menu belong to the window.
fun floatingAfter(before: AppState, after: AppState): Floating? =
  after.overlays.floating?.takeUnless { (it is Floating.Popup || it is Floating.ActionQuestion) && before.active != after.active }
