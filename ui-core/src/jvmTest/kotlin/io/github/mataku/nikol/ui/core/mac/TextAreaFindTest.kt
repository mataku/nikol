package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.settings.core.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TextAreaFindTest {
  private val ground = Color(0xFF202020)
  private val finds = TextFinds()
  private val events = ArrayList<String>()
  private val short = "Review the pull requests.\nThen review the issues.\nREVIEW twice."

  private fun show(text: String = short, actions: ComposeUiTest.() -> Unit) = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalMacColors provides MacColors.from(Theme.DEFAULT), LocalTextFinds provides finds) {
        FormKeys(onSubmit = { events += "submit" }, onCancel = { events += "cancel" }) {
          Column(Modifier.testTag("ground").background(ground)) {
            MacTextField("", {}, "line", outlined = false)
            Box(Modifier.size(400.dp, 160.dp)) { MacTextArea(text, {}, "area", Modifier.fillMaxSize(), outlined = false, fills = true) }
          }
        }
      }
    }
    waitForIdle()
    actions()
    waitForIdle()
  }

  private fun ComposeUiTest.find(query: String) {
    onNodeWithTag("area").performClick()
    runOnIdle { assertTrue(finds.open()) }
    waitForIdle()
    onNodeWithTag("area-find-field").assertIsFocused().performTextInput(query)
    waitForIdle()
  }

  private fun ComposeUiTest.count() = onNodeWithTag("area-find-count")

  private fun ComposeUiTest.selection(): TextRange? = onNodeWithTag("area").fetchSemanticsNode().config.getOrNull(SemanticsProperties.TextSelectionRange)

  @Test
  fun findReachesOnlyTheLongFieldThatHasTheKeyboard() = show {
    assertFalse(finds.open())
    onNodeWithTag("line").performClick()
    runOnIdle { assertFalse(finds.open()) }
    onNodeWithTag("area-find-bar").assertDoesNotExist()
    onNodeWithTag("area").performClick()
    runOnIdle { assertTrue(finds.open()) }
    waitForIdle()
    onNodeWithTag("area-find-bar").assertExists()
  }

  @Test
  fun theBarCountsTheMatchesAndGoesThroughThemBothWays() = show {
    find("review")
    count().assertTextEquals("1 / 3")
    onNodeWithTag("area-find-field").performKeyInput { pressKey(Key.Enter) }
    count().assertTextEquals("2 / 3")
    runOnIdle { finds.step(forward = true) }
    count().assertTextEquals("3 / 3")
    onNodeWithTag("area-find-down").performClick()
    count().assertTextEquals("1 / 3")
    onNodeWithTag("area-find-field").performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) } }
    count().assertTextEquals("3 / 3")
    onNodeWithTag("area-find-up").performClick()
    count().assertTextEquals("2 / 3")
    assertEquals(emptyList(), events)
  }

  @Test
  fun aQueryThatIsNowhereSaysSo() = show {
    find("merge")
    count().assertTextEquals("No results")
  }

  // Escape is the form's Cancel elsewhere; with the bar open it closes the bar, from the bar and from the field.
  @Test
  fun escapeClosesTheBarAndLeavesTheMatchSelectedInTheField() = show {
    find("review")
    onNodeWithTag("area-find-field").performKeyInput { pressKey(Key.Enter) }
    onNodeWithTag("area-find-field").performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    onNodeWithTag("area-find-bar").assertDoesNotExist()
    onNodeWithTag("area").assertIsFocused()
    assertEquals(TextRange(31, 37), selection())
    runOnIdle { assertTrue(finds.open()) }
    waitForIdle()
    onNodeWithTag("area").performClick().performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    onNodeWithTag("area-find-bar").assertDoesNotExist()
    assertEquals(emptyList(), events)
    onNodeWithTag("area").performKeyInput { pressKey(Key.Escape) }
    assertEquals(listOf("cancel"), events)
  }

  // A held key repeats: the Escape that closed the bar must not go on to cancel the form.
  @Test
  fun escapeHeldInTheBarClosesItWithoutCancellingTheForm() = show {
    find("review")
    onNodeWithTag("area-find-field").performKeyInput {
      keyDown(Key.Escape)
      advanceEventTime(2_000)
      keyUp(Key.Escape)
    }
    waitForIdle()
    onNodeWithTag("area-find-bar").assertDoesNotExist()
    assertEquals(emptyList(), events)
    onNodeWithTag("area").performKeyInput { pressKey(Key.Escape) }
    assertEquals(listOf("cancel"), events)
  }

  // The user's own place in the text is theirs: only a match they went to takes the selection.
  @Test
  fun closingABarThatWentNowhereLeavesTheCursorWhereItWas() = show {
    find("review")
    onNodeWithTag("area-find-close").performClick()
    waitForIdle()
    onNodeWithTag("area").performClick()
    onNodeWithTag("area").performTextInputSelection(TextRange(5))
    runOnIdle { assertTrue(finds.open()) }
    waitForIdle()
    onNodeWithTag("area-find-field").performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    assertEquals(TextRange(5), selection())
  }

  @Test
  fun aCursorMovedUnderTheOpenBarIsKeptWhenTheBarCloses() = show {
    find("review")
    onNodeWithTag("area").performClick()
    onNodeWithTag("area").performTextInputSelection(TextRange(5))
    onNodeWithTag("area-find-close").performClick()
    waitForIdle()
    assertEquals(TextRange(5), selection())
  }

  @Test
  fun theCloseButtonClosesTheBar() = show {
    find("review")
    onNodeWithTag("area-find-close").performClick()
    waitForIdle()
    onNodeWithTag("area-find-bar").assertDoesNotExist()
  }

  @Test
  fun aMatchOutOfSightIsScrolledToAndMarked() = show((1..80).joinToString("\n") { if (it == 60) "the needle" else "line $it" }) {
    val accent = MacColors.from(Theme.DEFAULT).accent
    fun marked() = onNodeWithTag("area").captureToImage().toPixelMap().let { map ->
      (0 until map.height).any { y -> (0 until map.width step 2).any { x -> map[x, y].let { it.blue > 0.5f && it.red < 0.3f && accent.blue > 0.5f } } }
    }
    assertFalse(marked())
    find("needle")
    count().assertTextEquals("1 / 1")
    assertTrue(marked(), "the match is drawn in the part of the field on screen")
  }

  // Typing above a match moves the match's place in the text, which is no reason to go back to it: the field would jump away from the cursor at every key.
  @Test
  fun typingInTheFieldUnderAnOpenBarStaysAtTheCursor() = show((1..80).joinToString("\n") { if (it == 60) "the needle" else "line $it" }) {
    find("needle")
    onNodeWithTag("area").performClick()
    onNodeWithTag("area").performTextInputSelection(TextRange(0))
    onNodeWithTag("area").performTextInput("x")
    waitForIdle()
    onNodeWithTag("area").assertTextContains("xline 1", substring = true)
    val accent = MacColors.from(Theme.DEFAULT).accent
    val map = onNodeWithTag("area").captureToImage().toPixelMap()
    assertFalse((0 until map.height).any { y -> (0 until map.width step 2).any { x -> map[x, y].let { it.blue > 0.5f && it.red < 0.3f && accent.blue > 0.5f } } }, "the field went back to the match")
  }

  @Test
  fun aFieldAsHighAsItsLinesIsNotSearched() = runComposeUiTest {
    setContent { CompositionLocalProvider(LocalTextFinds provides finds) { MacTextArea(short, {}, "area") } }
    onNodeWithTag("area").performClick()
    runOnIdle { assertFalse(finds.open()) }
  }
}
