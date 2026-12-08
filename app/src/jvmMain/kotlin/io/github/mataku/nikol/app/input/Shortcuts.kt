package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.app.state.Command
import java.awt.event.InputEvent
import java.awt.event.KeyEvent

private val KEY_CODES: Map<Int, String> = buildMap {
  for (code in KeyEvent.VK_A..KeyEvent.VK_Z) put(code, ('a' + (code - KeyEvent.VK_A)).toString())
  for (code in KeyEvent.VK_0..KeyEvent.VK_9) put(code, ('0' + (code - KeyEvent.VK_0)).toString())
  for (code in KeyEvent.VK_F1..KeyEvent.VK_F12) put(code, "f${code - KeyEvent.VK_F1 + 1}")
  put(KeyEvent.VK_MINUS, "-")
  put(KeyEvent.VK_EQUALS, "=")
  put(KeyEvent.VK_OPEN_BRACKET, "[")
  put(KeyEvent.VK_CLOSE_BRACKET, "]")
  put(KeyEvent.VK_BACK_SLASH, "\\")
  put(KeyEvent.VK_SEMICOLON, ";")
  put(KeyEvent.VK_QUOTE, "'")
  put(KeyEvent.VK_COMMA, ",")
  put(KeyEvent.VK_PERIOD, ".")
  put(KeyEvent.VK_SLASH, "/")
  put(KeyEvent.VK_BACK_QUOTE, "`")
  put(KeyEvent.VK_UP, "up")
  put(KeyEvent.VK_DOWN, "down")
  put(KeyEvent.VK_LEFT, "left")
  put(KeyEvent.VK_RIGHT, "right")
  put(KeyEvent.VK_ENTER, "enter")
  put(KeyEvent.VK_ESCAPE, "escape")
  put(KeyEvent.VK_TAB, "tab")
  put(KeyEvent.VK_SPACE, "space")
  put(KeyEvent.VK_BACK_SPACE, "backspace")
  put(KeyEvent.VK_DELETE, "delete")
  put(KeyEvent.VK_HOME, "home")
  put(KeyEvent.VK_END, "end")
  put(KeyEvent.VK_PAGE_UP, "pageup")
  put(KeyEvent.VK_PAGE_DOWN, "pagedown")
}

private val CODES_OF_KEYS: Map<String, Int> = KEY_CODES.entries.associate { (code, key) -> key to code }

/** The AWT key code of a chord's key, for toolkit parts that take one, such as a menu item's shortcut. */
fun awtKeyCodeOf(chord: KeyChord): Int? = CODES_OF_KEYS[chord.key]

fun keyChordOf(event: KeyEvent): KeyChord? {
  if (event.id != KeyEvent.KEY_PRESSED) return null
  val modifiers = event.modifiersEx
  return keyChordOf(
    event.keyCode,
    cmd = modifiers and InputEvent.META_DOWN_MASK != 0,
    shift = modifiers and InputEvent.SHIFT_DOWN_MASK != 0,
    alt = modifiers and InputEvent.ALT_DOWN_MASK != 0,
    ctrl = modifiers and InputEvent.CTRL_DOWN_MASK != 0,
  )
}

// Compose Desktop gives the AWT key code as a key's native code, so both kinds of event read through this one table.
fun keyChordOf(keyCode: Int, cmd: Boolean, shift: Boolean, alt: Boolean, ctrl: Boolean): KeyChord? =
  KEY_CODES[keyCode]?.let { KeyChord(it, cmd = cmd, shift = shift, alt = alt, ctrl = ctrl) }

fun shortcut(event: KeyEvent, keys: KeyMap = KeyMap.DEFAULT): Command? = keyChordOf(event)?.let(keys::command)
