package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.lens.LensNode
import io.github.mataku.nikol.lens.LensPanel
import io.github.mataku.nikol.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class LensListPartsTest {
  private val minute = 60_000L

  private val panel = { tree: LensNode -> LensPanel("Agents", tree, error = null) }

  @Test
  fun anAgeShowsHowLongAgoInItsLargestUnit() = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalLensClock provides { 5 * minute + 10_000 }) {
        LensPanelView(panel(LensNode.Age(since = 0)), Theme.DEFAULT, {}, Modifier.fillMaxSize())
      }
    }
    onNodeWithText("5m").assertExists()
  }

  @Test
  fun anAgeUnderAMinuteShowsNothing() = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalLensClock provides { 59_000L }) {
        LensPanelView(panel(LensNode.Row(listOf(LensNode.Text("Fix"), LensNode.Age(since = 0)))), Theme.DEFAULT, {}, Modifier.fillMaxSize())
      }
    }
    onNodeWithText("Fix").assertExists()
    val anAge = SemanticsMatcher("an age") { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.any(Char::isDigit) } }
    onAllNodes(anAge).assertCountEquals(0)
  }

  @Test
  fun aMenuItemSendsTheButtonsIdAndTheItems() = runComposeUiTest {
    val chosen = mutableListOf<Pair<String, String>>()
    val clicked = mutableListOf<String>()
    val button = LensNode.Button("tab:3", listOf(LensNode.Text("Worker")), menu = listOf(LensNode.MenuItem("close", "Close")))
    setContent {
      CompositionLocalProvider(LocalLensMenu provides { id, item -> chosen += id to item }) {
        LensPanelView(panel(button), Theme.DEFAULT, { clicked += it }, Modifier.fillMaxSize())
      }
    }
    onNodeWithText("Worker").performMouseInput { rightClick() }
    onNodeWithText("Close").performClick()
    assertEquals(listOf("tab:3" to "close"), chosen)
    assertEquals(emptyList(), clicked)
  }

  // A popup or the footer has nowhere to send the item, and a menu whose items do nothing would only mislead.
  @Test
  fun aButtonOpensNoMenuWhereNoneCanBeSent() = runComposeUiTest {
    val button = LensNode.Button("tab:3", listOf(LensNode.Text("Worker")), menu = listOf(LensNode.MenuItem("close", "Close")))
    setContent { LensPanelView(panel(button), Theme.DEFAULT, {}, Modifier.fillMaxSize()) }
    onNodeWithText("Worker").performMouseInput { rightClick() }
    onAllNodesWithText("Close").assertCountEquals(0)
  }

  @Test
  fun anAgentIconIsDrawnByWhatTheWindowProvides() = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalLensAgentIcon provides { app, modifier -> BasicText("icon of $app", modifier) }) {
        LensPanelView(panel(LensNode.AgentIcon("codex")), Theme.DEFAULT, {}, Modifier.fillMaxSize())
      }
    }
    onNodeWithText("icon of codex").assertExists()
  }

  // The sidebar's two lists each take half of its height, however few rows the first one holds.
  @Test
  fun listsThatGrowShareTheHeightLeftInTheirColumn() = runComposeUiTest {
    val tree = LensNode.Column(
      listOf(
        LensNode.Scroll(listOf(LensNode.Text("first")), grow = 1),
        LensNode.Scroll(listOf(LensNode.Text("second")), grow = 1),
      ),
    )
    setContent { LensPanelView(panel(tree), Theme.DEFAULT, {}, Modifier.size(200.dp, 600.dp)) }
    val second = onNodeWithText("second").getUnclippedBoundsInRoot().top
    assertTrue(second > 280.dp && second < 330.dp, "the second list starts at $second")
  }
}
