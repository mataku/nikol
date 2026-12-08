package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.app.state.Command

// The list closes first, as a popup does: a shortcut such as Cmd+F that opens something without closing the list would take the
// keyboard and leave the list drawn with nothing to close it. A popup or the new tab menu takes the list's place by itself; closing the
// list first would leave a moment with nothing open, in which an open find bar is asked to take the keyboard the popup then asks for too.
fun shortcutListCommands(command: Command): List<Command> = when (command) {
  Command.ToggleShortcuts -> listOf(Command.HideShortcuts)
  is Command.TogglePopup, Command.OpenNewTabMenu -> listOf(command)
  else -> listOf(Command.HideShortcuts, command)
}
