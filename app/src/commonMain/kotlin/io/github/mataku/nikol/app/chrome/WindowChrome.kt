package io.github.mataku.nikol.app.chrome

import io.github.mataku.nikol.app.terminal.titleTopic
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.app.state.AppState

/** The window's title: the shown terminal's title without an agent's leading spinner, or the app's name while it has none. */
// Without the spinner, so that the window's title, which macOS shows in its Window menu and Mission Control, does not change several times a second while an agent works.
fun windowTitle(state: AppState): String = state.active?.let { state.terminals[it]?.title }?.let(::titleTopic)?.ifBlank { null } ?: "Nikol"

/** Whether the shown terminal takes the keyboard: not while an overlay that is typed into is open. */
fun terminalTakesFocus(state: AppState): Boolean = state.overlays.let {
  it.floating == null && it.find == null && !it.lensFieldFocused
}

/** The menu item that quits the other way than the settings say, or null when Quit cannot keep programs. */
fun quitTheOtherWayLabel(settings: Settings): String? = when {
  !settings.restoreWorkspaces -> null
  settings.keepsProgramsOnQuit -> "Quit Nikol and End All Programs"
  else -> "Quit Nikol and Keep Programs Running"
}
