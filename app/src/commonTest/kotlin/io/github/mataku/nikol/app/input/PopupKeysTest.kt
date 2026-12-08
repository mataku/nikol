package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.settings.core.KeyBinding
import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.settings.core.input.keyChord
import io.github.mataku.nikol.app.state.Command
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class PopupKeysTest {
  private val keys = keyMap(listOf(KeyBinding("cmd+shift+c", "lens.popup.toggle", JsonObject(mapOf("id" to JsonPrimitive("containers"))))))

  private fun press(text: String) = popupKey(keys, "containers", keyChord(text) ?: KeyChord(text))

  @Test
  fun escapeClosesThePopup() = assertEquals(PopupKey.Run(listOf(Command.ClosePopup)), press("escape"))

  @Test
  fun thePopupsOwnKeyOnlyClosesIt() = assertEquals(PopupKey.Run(listOf(Command.TogglePopup("containers"))), press("cmd+shift+c"))

  @Test
  fun aShortcutClosesThePopupBeforeItRuns() = assertEquals(PopupKey.Run(listOf(Command.ClosePopup, Command.CreateTab())), press("cmd+t"))

  private fun typed(text: String, field: PopupField = PopupField.FOCUSED) = popupKey(keys, "containers", keyChord(text) ?: KeyChord(text), field)

  @Test
  fun whileTheFieldComposesEveryKeyGoesToIt() {
    listOf("enter", "escape", "up", "down", "tab", "cmd+v", "cmd+t", "space").forEach {
      assertEquals(PopupKey.ToField, typed(it, PopupField.COMPOSING), it)
    }
  }

  @Test
  fun escapeClosesThePopupFromTheField() = assertEquals(PopupKey.Run(listOf(Command.ClosePopup)), typed("escape"))

  @Test
  fun keysThatMoveThroughTheListGoToTheLensFromTheField() {
    listOf("up", "down", "pageup", "pagedown", "enter", "tab", "shift+tab", "shift+enter").forEach {
      assertEquals(PopupKey.ToLens(keyChord(it) ?: KeyChord(it)), typed(it), it)
    }
  }

  @Test
  fun typingAndMovingTheCursorGoToTheField() {
    listOf("a", "shift+a", "1", "/", "space", "backspace", "delete", "left", "shift+right", "home", "end").forEach {
      assertEquals(PopupKey.ToField, typed(it), it)
    }
  }

  // Cmd+V is nikol's paste into the terminal; taken as a shortcut, it would close the popup and paste behind it.
  @Test
  fun editingShortcutsGoToTheFieldBeforeNikols() {
    listOf("cmd+v", "cmd+c", "cmd+x", "cmd+a", "cmd+z", "cmd+shift+z", "cmd+left", "cmd+shift+right", "cmd+backspace").forEach {
      assertEquals(PopupKey.ToField, typed(it), it)
    }
  }

  @Test
  fun optionAndEmacsKeysGoToTheFieldUnlessTheyAreShortcuts() {
    listOf("alt+left", "alt+backspace", "alt+e", "ctrl+a", "ctrl+e", "ctrl+k", "ctrl+h").forEach {
      assertEquals(PopupKey.ToField, typed(it), it)
    }
    val bound = keyMap(listOf(KeyBinding("ctrl+a", "tab.create")))
    assertEquals(PopupKey.Run(listOf(Command.ClosePopup, Command.CreateTab())), popupKey(bound, "containers", KeyChord("a", ctrl = true), PopupField.FOCUSED))
  }

  @Test
  fun otherShortcutsStillWorkFromTheField() {
    assertEquals(PopupKey.Run(listOf(Command.ClosePopup, Command.CreateTab())), typed("cmd+t"))
    assertEquals(PopupKey.Run(listOf(Command.TogglePopup("containers"))), typed("cmd+shift+c"))
  }

  @Test
  fun otherChordsGoToTheLensFromTheField() {
    assertEquals(PopupKey.ToLens(KeyChord("o", ctrl = true)), typed("ctrl+o"))
    assertEquals(PopupKey.ToLens(KeyChord("k", cmd = true)), typed("cmd+k"))
  }

  @Test
  fun otherKeysGoToTheLens() {
    assertEquals(PopupKey.ToLens(KeyChord("down")), press("down"))
    assertEquals(PopupKey.ToLens(KeyChord("r", shift = true)), press("shift+r"))
    assertEquals(PopupKey.ToLens(KeyChord("k", cmd = true)), press("cmd+k"))
    assertEquals(PopupKey.ToLens(KeyChord("escape", shift = true)), press("shift+escape"))
  }
}
