package io.github.mataku.nikol.app.input

import io.github.mataku.nikol.settings.core.input.KeyChord
import io.github.mataku.nikol.settings.core.input.keyChord
import io.github.mataku.nikol.app.state.Command
import kotlin.test.Test
import kotlin.test.assertEquals

class FindKeysTest {
  private fun press(text: String, composing: Boolean = false) = findKey(KeyMap.DEFAULT, keyChord(text) ?: KeyChord(text), composing)

  private fun runs(vararg commands: Command) = FindKey.Run(commands.toList())

  @Test
  fun enterGoesToOlderMatchesAndShiftEnterToNewer() {
    assertEquals(runs(Command.FindNext), press("enter"))
    assertEquals(runs(Command.FindPrevious), press("shift+enter"))
  }

  @Test
  fun escapeClosesTheBar() = assertEquals(runs(Command.CloseFind), press("escape"))

  @Test
  fun anImeCompositionKeepsEveryKey() {
    assertEquals(FindKey.ToField, press("enter", composing = true))
    assertEquals(FindKey.ToField, press("escape", composing = true))
  }

  @Test
  fun editingKeysStayInTheField() {
    for (key in listOf("cmd+a", "cmd+c", "cmd+v", "cmd+x", "cmd+z", "cmd+shift+z", "left", "backspace", "a")) assertEquals(FindKey.ToField, press(key), key)
  }

  @Test
  fun nikolsShortcutsRun() {
    assertEquals(runs(Command.FindNext), press("cmd+g"))
    assertEquals(runs(Command.FindPrevious), press("cmd+shift+g"))
    assertEquals(runs(Command.OpenFind), press("cmd+f"))
    assertEquals(runs(Command.CreateTab()), press("cmd+t"))
  }
}
