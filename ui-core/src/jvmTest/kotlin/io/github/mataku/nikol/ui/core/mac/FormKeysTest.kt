package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class FormKeysTest {
  private val events = ArrayList<String>()
  private val button = FocusRequester()

  private fun show(actions: ComposeUiTest.() -> Unit) = runComposeUiTest {
    setContent {
      FormKeys(onSubmit = { events += "submit" }, onCancel = { events += "cancel" }) {
        Column {
          MacTextField("", {}, "line")
          MacTextArea("", {}, "area")
          MacPushButton("Show in Finder", { events += "show" }, Modifier.testTag("button").focusRequester(button))
        }
      }
    }
    actions()
    waitForIdle()
  }

  private fun ComposeUiTest.press(tag: String, key: Key, command: Boolean = false) =
    onNodeWithTag(tag).performKeyInput { if (command) withKeyDown(Key.MetaLeft) { pressKey(key) } else pressKey(key) }

  @Test
  fun returnInAFieldOfOneLineAnswersTheFormOnce() {
    show {
      onNodeWithTag("line").performClick()
      press("line", Key.Enter)
    }
    assertEquals(listOf("submit"), events)
  }

  @Test
  fun returnInAFieldOfSeveralLinesIsALineBreakAndCommandReturnAnswers() {
    show {
      onNodeWithTag("area").performClick()
      press("area", Key.Enter)
      waitForIdle()
      onNodeWithTag("area").assertTextContains("\n")
      assertEquals(emptyList(), events)
      press("area", Key.Enter, command = true)
    }
    assertEquals(listOf("submit"), events)
  }

  @Test
  fun escapeAndCommandPeriodCancelFromAnyControl() {
    show {
      onNodeWithTag("area").performClick()
      press("area", Key.Escape)
      press("area", Key.Period, command = true)
      runOnIdle { button.requestFocus() }
      press("button", Key.Escape)
    }
    assertEquals(listOf("cancel", "cancel", "cancel"), events)
  }

  // As before the form took keys: Return and Space press the button the keyboard is on.
  @Test
  fun aButtonWithTheKeyboardTakesReturnItself() {
    show {
      runOnIdle { button.requestFocus() }
      press("button", Key.Enter)
    }
    assertEquals(listOf("show"), events)
  }

  // A held key repeats, and a button takes only the first press: the rest must not go on to answer the form from Cancel.
  @Test
  fun returnHeldOnAButtonDoesNotAnswerTheForm() {
    show {
      runOnIdle { button.requestFocus() }
      onNodeWithTag("button").performKeyInput {
        keyDown(Key.Enter)
        advanceEventTime(2_000)
        keyUp(Key.Enter)
      }
      onNodeWithTag("button").performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.Enter) } }
    }
    assertEquals(emptyList(), events.filter { it != "show" })
  }

  @Test
  fun aFieldOutsideAFormLeavesTheKeysAlone() = runComposeUiTest {
    setContent { MacTextField("", {}, "line") }
    onNodeWithTag("line").performClick()
    press("line", Key.Enter)
    press("line", Key.Escape)
  }
}
