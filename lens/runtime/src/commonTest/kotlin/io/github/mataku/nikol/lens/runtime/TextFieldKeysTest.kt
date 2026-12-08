package io.github.mataku.nikol.lens.runtime

import kotlin.test.Test
import kotlin.test.assertEquals

class TextFieldKeysTest {
  private fun press(key: String, modified: Boolean = false, composing: Boolean = false) = textFieldKey(key, modified, composing)

  @Test
  fun enterSubmitsTheText() = assertEquals(TextFieldKey.SUBMIT, press("enter"))

  @Test
  fun escapeCancels() = assertEquals(TextFieldKey.CANCEL, press("escape"))

  @Test
  fun anImeCompositionKeepsEveryKey() {
    assertEquals(TextFieldKey.TO_FIELD, press("enter", composing = true))
    assertEquals(TextFieldKey.TO_FIELD, press("escape", composing = true))
  }

  @Test
  fun otherKeysGoToTheField() {
    for (key in listOf("a", "backspace", "left")) assertEquals(TextFieldKey.TO_FIELD, press(key), key)
    assertEquals(TextFieldKey.TO_FIELD, press("enter", modified = true))
  }
}
