package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.settings.core.KeyBinding
import io.github.mataku.nikol.settings.core.input.KEY_NAMES
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.app.state.Axis
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.Direction
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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
    assertEquals(Command.CreateTab(), shortcut(press(KeyEvent.VK_T, cmd)))
    assertEquals(Command.CloseTab(), shortcut(press(KeyEvent.VK_W, cmd)))
    assertEquals(Command.NextTab, shortcut(press(KeyEvent.VK_CLOSE_BRACKET, shiftCmd)))
    assertEquals(Command.PreviousTab, shortcut(press(KeyEvent.VK_OPEN_BRACKET, shiftCmd)))
  }

  @Test
  fun commandSlashTogglesTheShortcutList() {
    assertEquals(Command.ToggleShortcuts, shortcut(press(KeyEvent.VK_SLASH, cmd)))
  }

  @Test
  fun aKeySetInTheSettingsRunsItsCommand() {
    val keys = keyMap(listOf(KeyBinding("cmd+shift+c", "lens.popup.toggle", JsonObject(mapOf("id" to JsonPrimitive("containers"))))))
    assertEquals(Command.TogglePopup("containers"), shortcut(press(KeyEvent.VK_C, shiftCmd), keys))
  }

  @Test
  fun everyKeyANameIsGivenToReadsBackAsThatName() {
    for (name in KEY_NAMES) {
      val chord = (0..0xFFFF).asSequence().mapNotNull { code -> keyChordOf(press(code, cmd))?.takeIf { it.key == name } }.firstOrNull()
      assertEquals(KeyChord(name, cmd = true), chord, name)
    }
  }

  @Test
  fun otherKeysAreNotShortcuts() {
    assertNull(shortcut(press(KeyEvent.VK_C, InputEvent.CTRL_DOWN_MASK)))
    assertNull(shortcut(press(KeyEvent.VK_C, shiftCmd)))
    assertNull(shortcut(press(KeyEvent.VK_D, InputEvent.CTRL_DOWN_MASK)))
    assertNull(shortcut(KeyEvent(source, KeyEvent.KEY_RELEASED, 0, cmd, KeyEvent.VK_C, KeyEvent.CHAR_UNDEFINED)))
  }

  @Test
  fun paneKeysSplitMoveAndClose() {
    val ctrlCmd = cmd or InputEvent.CTRL_DOWN_MASK
    assertEquals(Command.SplitPane(Axis.HORIZONTAL, null), shortcut(press(KeyEvent.VK_D, cmd)))
    assertEquals(Command.SplitPane(Axis.VERTICAL, null), shortcut(press(KeyEvent.VK_D, shiftCmd)))
    assertEquals(Command.FocusPane(Direction.LEFT), shortcut(press(KeyEvent.VK_LEFT, optionCmd)))
    assertEquals(Command.FocusPane(Direction.DOWN), shortcut(press(KeyEvent.VK_DOWN, optionCmd)))
    assertEquals(Command.NextPane, shortcut(press(KeyEvent.VK_CLOSE_BRACKET, cmd)))
    assertEquals(Command.PreviousPane, shortcut(press(KeyEvent.VK_OPEN_BRACKET, cmd)))
    assertEquals(Command.EqualizePanes, shortcut(press(KeyEvent.VK_EQUALS, ctrlCmd)))
    assertEquals(Command.CloseTabGroup(), shortcut(press(KeyEvent.VK_W, shiftCmd)))
  }
}
