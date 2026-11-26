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
  private val cmd = InputEvent.META_DOWN_MASK
  private val shiftCmd = InputEvent.META_DOWN_MASK or InputEvent.SHIFT_DOWN_MASK
  private val optionCmd = InputEvent.META_DOWN_MASK or InputEvent.ALT_DOWN_MASK

  private fun press(code: Int, modifiers: Int) = KeyEvent(source, KeyEvent.KEY_PRESSED, 0, modifiers, code, KeyEvent.CHAR_UNDEFINED)

  @Test
  fun commandCopiesAndPastes() {
    assertEquals(Command.Copy, shortcut(press(KeyEvent.VK_C, cmd)))
    assertEquals(Command.Paste, shortcut(press(KeyEvent.VK_V, cmd)))
  }

  @Test
  fun workspacesAreCreatedAndSwitchedFromTheKeyboard() {
    assertEquals(Command.CreateWorkspace(), shortcut(press(KeyEvent.VK_N, cmd)))
    assertEquals(Command.SelectWorkspaceAt(0), shortcut(press(KeyEvent.VK_1, cmd)))
    assertEquals(Command.SelectWorkspaceAt(8), shortcut(press(KeyEvent.VK_9, cmd)))
    assertEquals(Command.NextWorkspace, shortcut(press(KeyEvent.VK_CLOSE_BRACKET, optionCmd)))
    assertEquals(Command.PreviousWorkspace, shortcut(press(KeyEvent.VK_OPEN_BRACKET, optionCmd)))
  }

  @Test
  fun tabsAreCreatedSwitchedAndClosedFromTheKeyboard() {
    assertEquals(Command.CreateTab, shortcut(press(KeyEvent.VK_T, cmd)))
    assertEquals(Command.CloseTab(), shortcut(press(KeyEvent.VK_W, cmd)))
    assertEquals(Command.NextTab, shortcut(press(KeyEvent.VK_CLOSE_BRACKET, shiftCmd)))
    assertEquals(Command.PreviousTab, shortcut(press(KeyEvent.VK_OPEN_BRACKET, shiftCmd)))
  }

  @Test
  fun commandSlashTogglesTheShortcutList() {
    assertEquals(Command.ToggleShortcuts, shortcut(press(KeyEvent.VK_SLASH, cmd)))
  }

  @Test
  fun everyListedKeyRunsTheListedCommand() {
    for (listed in shortcuts) {
      listed.keyCodes.forEachIndexed { index, code ->
        assertEquals(listed.command(index), shortcut(press(code, listed.modifiers)), listed.keys)
      }
    }
  }

  @Test
  fun otherKeysAreNotShortcuts() {
    assertNull(shortcut(press(KeyEvent.VK_C, InputEvent.CTRL_DOWN_MASK)))
    assertNull(shortcut(press(KeyEvent.VK_C, shiftCmd)))
    assertNull(shortcut(press(KeyEvent.VK_CLOSE_BRACKET, cmd)))
    assertNull(shortcut(press(KeyEvent.VK_W, shiftCmd)))
    assertNull(shortcut(KeyEvent(source, KeyEvent.KEY_RELEASED, 0, cmd, KeyEvent.VK_C, KeyEvent.CHAR_UNDEFINED)))
  }
}
