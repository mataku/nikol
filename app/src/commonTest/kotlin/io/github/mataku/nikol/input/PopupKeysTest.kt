package io.github.mataku.nikol.input

import io.github.mataku.nikol.settings.KeyBinding
import io.github.mataku.nikol.state.Command
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class PopupKeysTest {
  private val keys = keyMap(listOf(KeyBinding("cmd+shift+c", "mod.popup.toggle", JsonObject(mapOf("id" to JsonPrimitive("containers"))))))

  private fun press(text: String) = popupKey(keys, "containers", keyChord(text) ?: KeyChord(text))

  @Test
  fun escapeClosesThePopup() = assertEquals(PopupKey.Run(listOf(Command.ClosePopup)), press("escape"))

  @Test
  fun thePopupsOwnKeyOnlyClosesIt() = assertEquals(PopupKey.Run(listOf(Command.TogglePopup("containers"))), press("cmd+shift+c"))

  @Test
  fun aShortcutClosesThePopupBeforeItRuns() = assertEquals(PopupKey.Run(listOf(Command.ClosePopup, Command.CreateTab())), press("cmd+t"))

  @Test
  fun otherKeysGoToTheMod() {
    assertEquals(PopupKey.ToMod(KeyChord("down")), press("down"))
    assertEquals(PopupKey.ToMod(KeyChord("r", shift = true)), press("shift+r"))
    assertEquals(PopupKey.ToMod(KeyChord("k", cmd = true)), press("cmd+k"))
    assertEquals(PopupKey.ToMod(KeyChord("escape", shift = true)), press("shift+escape"))
  }
}
