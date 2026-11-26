package io.github.mataku.nikol.input

import io.github.mataku.nikol.state.Command
import java.awt.event.InputEvent
import java.awt.event.KeyEvent

private val bindings = mapOf(
  KeyEvent.VK_C to Command.Copy,
  KeyEvent.VK_V to Command.Paste,
)

private const val MODIFIERS = InputEvent.META_DOWN_MASK or InputEvent.CTRL_DOWN_MASK or InputEvent.ALT_DOWN_MASK or InputEvent.SHIFT_DOWN_MASK

fun shortcut(event: KeyEvent): Command? {
  if (event.id != KeyEvent.KEY_PRESSED || event.modifiersEx and MODIFIERS != InputEvent.META_DOWN_MASK) return null
  return bindings[event.keyCode]
}
