package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.settings.core.input.KeyAction
import io.github.mataku.nikol.settings.core.input.KeyChord

sealed interface Recorded {
  data object Cancel : Recorded

  data object Clear : Recorded

  data class Wait(val reason: String) : Recorded

  data class Set(val chord: KeyChord) : Recorded
}

// A key in use is never taken from the other shortcut: which of the two should keep it is the user's call, not nikol's.
fun recordKey(keys: KeyMap, action: KeyAction, chord: KeyChord): Recorded = when {
  chord.key == "escape" && !chord.hasModifier && !chord.shift -> Recorded.Cancel
  (chord.key == "backspace" || chord.key == "delete") && !chord.hasModifier && !chord.shift -> Recorded.Clear
  !chord.hasModifier -> Recorded.Wait("${chord.label} needs ⌘, ⌥ or ⌃")
  else -> keys.userOf(chord, action)?.let { Recorded.Wait("${chord.label} is used by ${it.description}") } ?: Recorded.Set(chord)
}
