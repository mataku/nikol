package io.github.mataku.nikol.chrome

import io.github.mataku.nikol.terminal.titleTopic
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.state.AppState

/** The window's title: the shown terminal's title without an agent's leading spinner, or the app's name while it has none. */
// Without the spinner, so that the window's title, which macOS shows in its Window menu and Mission Control, does not change several times a second while an agent works.
fun windowTitle(state: AppState): String = state.active?.let { state.terminals[it]?.title }?.let(::titleTopic)?.ifBlank { null } ?: "Nikol"

/** Whether the shown terminal takes the keyboard: not while an overlay that is typed into is open. */
fun terminalTakesFocus(state: AppState): Boolean = state.overlays.let {
  !it.showingShortcuts && !it.showingNewTabMenu && it.popupMod == null && it.find == null && it.renamingWorkspace == null
}

/** The menu item that quits the other way than the settings say, or null when Quit cannot keep programs. */
fun quitTheOtherWayLabel(settings: Settings): String? = when {
  !settings.restoreWorkspaces -> null
  settings.keepsProgramsOnQuit -> "Quit Nikol and End All Programs"
  else -> "Quit Nikol and Keep Programs Running"
}
