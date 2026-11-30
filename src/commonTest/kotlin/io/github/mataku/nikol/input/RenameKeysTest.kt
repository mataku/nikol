package io.github.mataku.nikol.input

import kotlin.test.Test
import kotlin.test.assertEquals

class RenameKeysTest {
  private fun press(text: String, composing: Boolean = false) = renameKey(keyChord(text) ?: KeyChord(text), composing)

  @Test
  fun enterKeepsTheName() = assertEquals(RenameKey.COMMIT, press("enter"))

  @Test
  fun escapeLeavesTheNameAsItWas() = assertEquals(RenameKey.CANCEL, press("escape"))

  @Test
  fun anImeCompositionKeepsEveryKey() {
    assertEquals(RenameKey.TO_FIELD, press("enter", composing = true))
    assertEquals(RenameKey.TO_FIELD, press("escape", composing = true))
  }

  @Test
  fun otherKeysGoToTheField() {
    for (key in listOf("a", "backspace", "left", "cmd+a", "cmd+v", "shift+enter")) assertEquals(RenameKey.TO_FIELD, press(key), key)
  }
}
