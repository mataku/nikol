package io.github.mataku.nikol.lens.runtime.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.LensPanel
import io.github.mataku.nikol.settings.core.terminal.Theme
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

  private val orderButton = LensNode.MenuButton(
    "order",
    listOf(LensNode.Text("Order")),
    listOf(LensNode.MenuItem("manual", "Manual", checked = true), LensNode.MenuItem("recent", "Last updated first")),
    tooltip = "Workspace order",
  )

  @Test
  fun aMenuButtonOpensItsItemsOnAClickAndSendsTheOneChosen() = runComposeUiTest {
    val chosen = mutableListOf<Pair<String, String>>()
    val clicked = mutableListOf<String>()
    setContent {
      CompositionLocalProvider(LocalLensMenu provides { id, item -> chosen += id to item }) {
        LensPanelView(panel(orderButton), Theme.DEFAULT, { clicked += it }, Modifier.fillMaxSize())
      }
    }
    onAllNodesWithText("Manual").assertCountEquals(0)
    onNodeWithText("Order").performClick()
    onNodeWithTag("lens-menu-order-check-0", useUnmergedTree = true).assertExists()
    onAllNodesWithTag("lens-menu-order-check-1", useUnmergedTree = true).assertCountEquals(0)
    onNodeWithText("Last updated first").performClick()
    assertEquals(listOf("order" to "recent"), chosen)
    assertEquals(emptyList(), clicked)
    onAllNodesWithText("Manual").assertCountEquals(0)
  }

  // The press on the button closes the menu as a click outside it; it must not open the menu again as a click on the button.
  @Test
  fun aSecondClickOnAMenuButtonClosesItsMenu() = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalLensMenu provides { _, _ -> }) { LensPanelView(panel(orderButton), Theme.DEFAULT, {}, Modifier.fillMaxSize()) }
    }
    onNodeWithText("Order").performMouseInput { click() }
    onNodeWithText("Manual").assertExists()
    onNodeWithText("Order").performMouseInput { click() }
    onAllNodesWithText("Manual").assertCountEquals(0)
    onNodeWithText("Order").performMouseInput { click() }
    onNodeWithText("Manual").assertExists()
  }

  @Test
  fun anOpenMenuClosesWhenTheLensDrawsOtherItemsAndStaysOpenOverTheSameOnes() = runComposeUiTest {
    var tree by mutableStateOf<LensNode>(orderButton)
    setContent {
      CompositionLocalProvider(LocalLensMenu provides { _, _ -> }) { LensPanelView(panel(tree), Theme.DEFAULT, {}, Modifier.fillMaxSize()) }
    }
    onNodeWithText("Order").performClick()
    tree = orderButton.copy(items = orderButton.items.toList())
    onNodeWithText("Manual").assertExists()
    tree = orderButton.copy(items = listOf(LensNode.MenuItem("close", "Close everything")))
    onAllNodesWithText("Close everything").assertCountEquals(0)
    onAllNodesWithText("Manual").assertCountEquals(0)
  }

  @Test
  fun aMenuButtonOpensNothingWhereNoItemCanBeSent() = runComposeUiTest {
    setContent { LensPanelView(panel(orderButton), Theme.DEFAULT, {}, Modifier.fillMaxSize()) }
    onNodeWithText("Order").performClick()
    onAllNodesWithText("Manual").assertCountEquals(0)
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
