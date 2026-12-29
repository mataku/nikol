package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.terminal.runtime.engine.GhosttyKey
import io.github.mataku.nikol.terminal.runtime.engine.KeyAction
import io.github.mataku.nikol.terminal.runtime.engine.KeyInput
import io.github.mataku.nikol.terminal.runtime.engine.KeyMods
import java.awt.event.KeyEvent

// AWT splits a text key into KEY_PRESSED, which has the key, and KEY_TYPED, which has the text; sending on the press alone would lose the text.
class KeyTranslator {
  sealed interface Result {
    data class Send(val input: KeyInput) : Result

    data object Consumed : Result

    data object Ignored : Result
  }

  private val sent = HashSet<Int>()
  private var waiting: KeyEvent? = null

  fun translate(event: KeyEvent): Result = when (event.id) {
    KeyEvent.KEY_PRESSED -> pressed(event)
    KeyEvent.KEY_TYPED -> typed(event)
    KeyEvent.KEY_RELEASED -> released(event)
    else -> Result.Ignored
  }

  fun reset() {
    sent.clear()
    waiting = null
  }

  private fun pressed(event: KeyEvent): Result {
    waiting = null
    if (event.isMetaDown || event.keyCode in modifierKeys) return Result.Ignored
    if (producesText(event)) {
      waiting = event
      return Result.Consumed
    }
    val key = keyOf(event) ?: return Result.Ignored
    return Result.Send(KeyInput(key, press(event.keyCode), mods(event), unshifted = unshifted(event.keyCode)))
  }

  private fun typed(event: KeyEvent): Result {
    if (event.isMetaDown) return Result.Ignored
    if (event.keyChar.isISOControl() || event.isControlDown) return Result.Consumed
    val press = waiting
    waiting = null
    val mods = mods(event)
    return Result.Send(
      KeyInput(
        key = press?.let(::keyOf) ?: GhosttyKey.UNIDENTIFIED,
        action = if (press == null) KeyAction.PRESS else press(press.keyCode),
        mods = mods,
        consumedMods = mods and (KeyMods.SHIFT or KeyMods.ALT),
        text = event.keyChar.toString(),
        unshifted = press?.let { unshifted(it.keyCode) } ?: 0,
      ),
    )
  }

  private fun released(event: KeyEvent): Result {
    if (!sent.remove(event.keyCode)) return Result.Ignored
    val key = keyOf(event) ?: return Result.Ignored
    return Result.Send(KeyInput(key, KeyAction.RELEASE, mods(event), unshifted = unshifted(event.keyCode)))
  }

  private fun press(keyCode: Int) = if (sent.add(keyCode)) KeyAction.PRESS else KeyAction.REPEAT

  private fun producesText(event: KeyEvent): Boolean {
    if (event.isControlDown) return false
    val char = event.keyChar
    return char != KeyEvent.CHAR_UNDEFINED && !char.isISOControl() && char !in ''..''
  }

  private fun mods(event: KeyEvent): Int =
    (if (event.isShiftDown) KeyMods.SHIFT else 0) or
      (if (event.isControlDown) KeyMods.CTRL else 0) or
      (if (event.isAltDown) KeyMods.ALT else 0)

  private fun keyOf(event: KeyEvent): Int? = when (val code = event.keyCode) {
    in KeyEvent.VK_A..KeyEvent.VK_Z -> GhosttyKey.A + (code - KeyEvent.VK_A)
    in KeyEvent.VK_0..KeyEvent.VK_9 -> GhosttyKey.DIGIT_0 + (code - KeyEvent.VK_0)
    in KeyEvent.VK_F1..KeyEvent.VK_F12 -> GhosttyKey.F1 + (code - KeyEvent.VK_F1)
    in KeyEvent.VK_F13..KeyEvent.VK_F20 -> GhosttyKey.F1 + 12 + (code - KeyEvent.VK_F13)
    in KeyEvent.VK_NUMPAD0..KeyEvent.VK_NUMPAD9 -> GhosttyKey.NUMPAD_0 + (code - KeyEvent.VK_NUMPAD0)
    KeyEvent.VK_ENTER -> if (event.keyLocation == KeyEvent.KEY_LOCATION_NUMPAD) GhosttyKey.NUMPAD_ENTER else GhosttyKey.ENTER
    else -> keys[code]
  }

  private fun unshifted(code: Int): Int = when (code) {
    in KeyEvent.VK_A..KeyEvent.VK_Z -> 'a'.code + (code - KeyEvent.VK_A)
    in KeyEvent.VK_0..KeyEvent.VK_9 -> code
    else -> punctuation[code]?.code ?: 0
  }

  private companion object {
    val modifierKeys = setOf(
      KeyEvent.VK_SHIFT,
      KeyEvent.VK_CONTROL,
      KeyEvent.VK_ALT,
      KeyEvent.VK_ALT_GRAPH,
      KeyEvent.VK_META,
      KeyEvent.VK_CAPS_LOCK,
    )

    val punctuation = mapOf(
      KeyEvent.VK_SPACE to ' ',
      KeyEvent.VK_BACK_QUOTE to '`',
      KeyEvent.VK_BACK_SLASH to '\\',
      KeyEvent.VK_OPEN_BRACKET to '[',
      KeyEvent.VK_CLOSE_BRACKET to ']',
      KeyEvent.VK_COMMA to ',',
      KeyEvent.VK_EQUALS to '=',
      KeyEvent.VK_MINUS to '-',
      KeyEvent.VK_PERIOD to '.',
      KeyEvent.VK_QUOTE to '\'',
      KeyEvent.VK_SEMICOLON to ';',
      KeyEvent.VK_SLASH to '/',
    )

    val keys = mapOf(
      KeyEvent.VK_SPACE to GhosttyKey.SPACE,
      KeyEvent.VK_BACK_QUOTE to GhosttyKey.BACKQUOTE,
      KeyEvent.VK_BACK_SLASH to GhosttyKey.BACKSLASH,
      KeyEvent.VK_OPEN_BRACKET to GhosttyKey.BRACKET_LEFT,
      KeyEvent.VK_CLOSE_BRACKET to GhosttyKey.BRACKET_RIGHT,
      KeyEvent.VK_COMMA to GhosttyKey.COMMA,
      KeyEvent.VK_EQUALS to GhosttyKey.EQUAL,
      KeyEvent.VK_MINUS to GhosttyKey.MINUS,
      KeyEvent.VK_PERIOD to GhosttyKey.PERIOD,
      KeyEvent.VK_QUOTE to GhosttyKey.QUOTE,
      KeyEvent.VK_SEMICOLON to GhosttyKey.SEMICOLON,
      KeyEvent.VK_SLASH to GhosttyKey.SLASH,
      KeyEvent.VK_BACK_SPACE to GhosttyKey.BACKSPACE,
      KeyEvent.VK_TAB to GhosttyKey.TAB,
      KeyEvent.VK_ESCAPE to GhosttyKey.ESCAPE,
      KeyEvent.VK_DELETE to GhosttyKey.DELETE,
      KeyEvent.VK_END to GhosttyKey.END,
      KeyEvent.VK_HELP to GhosttyKey.HELP,
      KeyEvent.VK_HOME to GhosttyKey.HOME,
      KeyEvent.VK_INSERT to GhosttyKey.INSERT,
      KeyEvent.VK_PAGE_DOWN to GhosttyKey.PAGE_DOWN,
      KeyEvent.VK_PAGE_UP to GhosttyKey.PAGE_UP,
      KeyEvent.VK_DOWN to GhosttyKey.ARROW_DOWN,
      KeyEvent.VK_LEFT to GhosttyKey.ARROW_LEFT,
      KeyEvent.VK_RIGHT to GhosttyKey.ARROW_RIGHT,
      KeyEvent.VK_UP to GhosttyKey.ARROW_UP,
      KeyEvent.VK_ADD to GhosttyKey.NUMPAD_ADD,
      KeyEvent.VK_DECIMAL to GhosttyKey.NUMPAD_DECIMAL,
      KeyEvent.VK_DIVIDE to GhosttyKey.NUMPAD_DIVIDE,
      KeyEvent.VK_MULTIPLY to GhosttyKey.NUMPAD_MULTIPLY,
      KeyEvent.VK_SUBTRACT to GhosttyKey.NUMPAD_SUBTRACT,
    )
  }
}
