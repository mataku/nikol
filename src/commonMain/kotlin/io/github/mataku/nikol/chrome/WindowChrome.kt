package io.github.mataku.nikol.chrome

import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.terminal.visibleText

/** The window's title: the shown terminal's title, or the app's name while it has none. */
fun windowTitle(state: AppState): String = state.active?.let { state.terminals[it]?.title }?.let(::visibleText)?.ifBlank { null } ?: "Nikol"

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
