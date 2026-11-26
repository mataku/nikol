package io.github.mataku.nikol.input

import io.github.mataku.nikol.state.Command
import java.awt.Canvas
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ShortcutsTest {
  private val source = Canvas()

  private fun press(code: Int, modifiers: Int) = KeyEvent(source, KeyEvent.KEY_PRESSED, 0, modifiers, code, KeyEvent.CHAR_UNDEFINED)

  @Test
  fun commandCopiesAndPastes() {
    assertEquals(Command.Copy, shortcut(press(KeyEvent.VK_C, InputEvent.META_DOWN_MASK)))
    assertEquals(Command.Paste, shortcut(press(KeyEvent.VK_V, InputEvent.META_DOWN_MASK)))
  }

  @Test
  fun otherKeysAreNotShortcuts() {
    assertNull(shortcut(press(KeyEvent.VK_C, InputEvent.CTRL_DOWN_MASK)))
    assertNull(shortcut(press(KeyEvent.VK_C, InputEvent.META_DOWN_MASK or InputEvent.SHIFT_DOWN_MASK)))
    assertNull(shortcut(KeyEvent(source, KeyEvent.KEY_RELEASED, 0, InputEvent.META_DOWN_MASK, KeyEvent.VK_C, KeyEvent.CHAR_UNDEFINED)))
  }
}
