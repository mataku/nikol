package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.settings.core.input.keyChord
import io.github.mataku.nikol.app.state.Command

sealed interface FindKey {
  data class Run(val commands: List<Command>) : FindKey

  data object ToField : FindKey
}

// Kept from nikol's shortcuts, which would otherwise take Cmd+C and Cmd+V for the terminal while the query is being edited.
private val EDITING = listOf("cmd+a", "cmd+c", "cmd+v", "cmd+x", "cmd+z", "cmd+shift+z").mapTo(HashSet()) { keyChord(it)!! }

/** What a key pressed in the find bar's field does; while an IME composes, every key is the IME's. */
fun findKey(keys: KeyMap, chord: KeyChord, composing: Boolean): FindKey {
  if (composing || chord in EDITING) return FindKey.ToField
  val plain = !chord.hasModifier
  return when {
    chord.key == "escape" && plain && !chord.shift -> FindKey.Run(listOf(Command.CloseFind))
    chord.key == "enter" && plain -> FindKey.Run(listOf(if (chord.shift) Command.FindPrevious else Command.FindNext))
    else -> keys.command(chord)?.let { FindKey.Run(listOf(it)) } ?: FindKey.ToField
  }
}
