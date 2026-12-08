package io.github.mataku.nikol.settings.core.input

data class KeyChord(val key: String, val cmd: Boolean = false, val shift: Boolean = false, val alt: Boolean = false, val ctrl: Boolean = false) {
  // Shift alone only changes the character typed, so a chord without another modifier would take keys from the terminal.
  val hasModifier: Boolean get() = cmd || alt || ctrl

  val text: String
    get() = buildList {
      if (cmd) add("cmd")
      if (shift) add("shift")
      if (alt) add("alt")
      if (ctrl) add("ctrl")
      add(key)
    }.joinToString("+")

  val label: String
    get() = buildString {
      if (ctrl) append('⌃')
      if (alt) append('⌥')
      if (shift) append('⇧')
      if (cmd) append('⌘')
      append(KEY_LABELS[key] ?: key.uppercase())
    }
}

private val KEY_LABELS = mapOf(
  "up" to "↑", "down" to "↓", "left" to "←", "right" to "→", "enter" to "↩", "escape" to "⎋", "tab" to "⇥", "space" to "Space",
  "backspace" to "⌫", "delete" to "⌦", "home" to "↖", "end" to "↘", "pageup" to "⇞", "pagedown" to "⇟",
)

val KEY_NAMES: Set<String> = buildSet {
  ('a'..'z').forEach { add(it.toString()) }
  ('0'..'9').forEach { add(it.toString()) }
  "-=[]\\;',./`".forEach { add(it.toString()) }
  (1..12).forEach { add("f$it") }
  addAll(KEY_LABELS.keys)
}

private val MODIFIER_NAMES = mapOf(
  "cmd" to "cmd", "command" to "cmd", "meta" to "cmd", "shift" to "shift",
  "alt" to "alt", "option" to "alt", "opt" to "alt", "ctrl" to "ctrl", "control" to "ctrl",
)

fun keyChord(text: String): KeyChord? {
  // "+" itself is not a key name here, so splitting on it never cuts a key in two.
  val parts = text.split('+').map { it.trim().lowercase() }
  if (parts.any { it.isEmpty() }) return null
  val modifiers = parts.dropLast(1).map { MODIFIER_NAMES[it] ?: return null }
  if (modifiers.size != modifiers.toSet().size) return null
  val key = parts.last().takeIf { it in KEY_NAMES } ?: return null
  return KeyChord(key, cmd = "cmd" in modifiers, shift = "shift" in modifiers, alt = "alt" in modifiers, ctrl = "ctrl" in modifiers)
}
