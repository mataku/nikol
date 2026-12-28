package io.github.mataku.nikol.ui.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FormKeyTest {
  private fun key(name: FormKeyName, command: Boolean = false, otherModifier: Boolean = false, composing: Boolean = false, severalLines: Boolean = false) =
    formKey(name, command, otherModifier, composing, severalLines)

  @Test
  fun returnAnswersTheFormAndEscapeCancelsIt() {
    assertEquals(FormKey.SUBMIT, key(FormKeyName.RETURN))
    assertEquals(FormKey.CANCEL, key(FormKeyName.ESCAPE))
  }

  @Test
  fun commandPeriodCancelsAsEscapeDoes() {
    assertEquals(FormKey.CANCEL, key(FormKeyName.PERIOD, command = true))
    assertNull(key(FormKeyName.PERIOD))
  }

  @Test
  fun inAFieldOfSeveralLinesReturnIsALineBreakAndCommandReturnAnswers() {
    assertNull(key(FormKeyName.RETURN, severalLines = true))
    assertEquals(FormKey.SUBMIT, key(FormKeyName.RETURN, command = true, severalLines = true))
    assertEquals(FormKey.CANCEL, key(FormKeyName.ESCAPE, severalLines = true))
  }

  // Return commits what the input method composes, and Escape drops it: neither is meant for the form.
  @Test
  fun whileTextIsComposedTheKeysBelongToTheInputMethod() {
    FormKeyName.entries.forEach { assertNull(key(it, command = it == FormKeyName.PERIOD, composing = true)) }
    assertNull(key(FormKeyName.RETURN, command = true, composing = true))
  }

  @Test
  fun aKeyHeldWithAnotherModifierIsNotTheForms() {
    FormKeyName.entries.forEach { assertNull(key(it, otherModifier = true)) }
    assertNull(key(FormKeyName.RETURN, command = true, otherModifier = true))
    assertNull(key(FormKeyName.ESCAPE, command = true))
  }
}
