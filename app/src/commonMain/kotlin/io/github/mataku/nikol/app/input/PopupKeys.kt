package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.app.state.Command

sealed interface PopupKey {
  data class Run(val commands: List<Command>) : PopupKey

  data class ToLens(val chord: KeyChord) : PopupKey

  /** Left to the popup's text field, which types or edits with it. */
  data object ToField : PopupKey
}

/** Whether the popup's text field has the keyboard, and whether the IME composes in it. */
enum class PopupField { NONE, FOCUSED, COMPOSING }

// nikol keeps Esc and its shortcuts, so that a lens that hangs never keeps the user in its popup;
// a shortcut closes the popup before it runs, since the popup belongs to what was on screen.
fun popupKey(keys: KeyMap, id: String, chord: KeyChord, field: PopupField = PopupField.NONE): PopupKey {
  // Every key goes to the IME while it composes, so that Enter and the arrows pick a candidate and Escape drops the composition.
  if (field == PopupField.COMPOSING) return PopupKey.ToField
  val command = keys.command(chord)
  if (field == PopupField.FOCUSED && takenByField(chord, command != null)) return PopupKey.ToField
  return when {
    chord.key == "escape" && !chord.hasModifier && !chord.shift -> PopupKey.Run(listOf(Command.ClosePopup))
    command == Command.TogglePopup(id) -> PopupKey.Run(listOf(command))
    command != null -> PopupKey.Run(listOf(Command.ClosePopup, command))
    else -> PopupKey.ToLens(chord)
  }
}

private val LIST_KEYS = setOf("up", "down", "pageup", "pagedown", "enter", "tab", "escape")

// Taken from nikol even when bound: Cmd+V is nikol's paste into the terminal, and as a shortcut it would close the popup and paste behind it.
private val EDITING = setOf("a", "c", "v", "x", "z", "left", "right", "backspace", "delete")

// With Shift, only redo and selecting to the line's ends edit; Cmd+Shift+C and the like stay nikol's or the lens's.
private val EDITING_WITH_SHIFT = setOf("z", "left", "right")

// macOS's Emacs keys in a text field; Ctrl+N and Ctrl+P are left out, since a one-line field has no line to move to and a lens may move its list with them.
private val EMACS = setOf("a", "e", "b", "f", "k", "h", "d")

internal fun takenByField(chord: KeyChord, bound: Boolean): Boolean {
  if (chord.key in LIST_KEYS) return false
  return when {
    chord.cmd -> !chord.ctrl && !chord.alt && chord.key in (if (chord.shift) EDITING_WITH_SHIFT else EDITING)
    chord.ctrl -> !chord.alt && chord.key in EMACS && !bound
    chord.alt -> !bound
    else -> true
  }
}
