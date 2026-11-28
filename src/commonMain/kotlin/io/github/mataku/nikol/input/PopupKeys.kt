package io.github.mataku.nikol.input

import io.github.mataku.nikol.state.Command

sealed interface PopupKey {
  data class Run(val commands: List<Command>) : PopupKey

  data class ToMod(val chord: KeyChord) : PopupKey
}

// nikol keeps Esc and its shortcuts, so that a mod that hangs never keeps the user in its popup;
// a shortcut closes the popup before it runs, since the popup belongs to what was on screen.
fun popupKey(keys: KeyMap, id: String, chord: KeyChord): PopupKey {
  val command = keys.command(chord)
  return when {
    chord.key == "escape" && !chord.hasModifier && !chord.shift -> PopupKey.Run(listOf(Command.ClosePopup))
    command == Command.TogglePopup(id) -> PopupKey.Run(listOf(command))
    command != null -> PopupKey.Run(listOf(Command.ClosePopup, command))
    else -> PopupKey.ToMod(chord)
  }
}
