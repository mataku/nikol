package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.chrome.SplitModel
import io.github.mataku.nikol.app.state.Axis
import io.github.mataku.nikol.app.state.SplitNode.Branch
import io.github.mataku.nikol.app.state.SplitNode.Leaf
import io.github.mataku.nikol.app.state.SplitSide
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SplitViewTest {
  private val a = TabId(1)
  private val b = TabId(2)
  private val c = TabId(3)
  private val model = SplitModel(
    Branch(Axis.HORIZONTAL, 0.25f, Leaf(a), Branch(Axis.VERTICAL, 0.5f, Leaf(b), Leaf(c))),
    b,
    mapOf(a to TerminalId(10), b to TerminalId(20), c to TerminalId(30)),
  )

  @Test
  fun eachPaneTakesItsShareAndKnowsWhetherItIsFocused() = runComposeUiTest {
    val focused = HashMap<TabId, Boolean>()
    setContent {
      SplitView(model, Color.Gray, PaneMinimum(10f, 10f), { _, _ -> }, Modifier.size(400.dp, 200.dp)) { tab, _, _, isFocused, modifier ->
        focused[tab] = isFocused
        Box(modifier.testTag("pane-${tab.value}"))
      }
    }
    waitForIdle()
    val left = onNodeWithTag("pane-1").getBoundsInRoot()
    val top = onNodeWithTag("pane-2").getBoundsInRoot()
    val bottom = onNodeWithTag("pane-3").getBoundsInRoot()
    assertEquals(100.dp, left.right - left.left)
    assertEquals(100.dp, top.left)
    assertEquals(100.dp, top.bottom)
    assertEquals(100.dp, bottom.top)
    assertEquals(mapOf(a to false, b to true, c to false), focused)
  }

  @Test
  fun draggingABorderReportsItsRatioWhenLetGo() = runComposeUiTest {
    val resized = ArrayList<Pair<List<SplitSide>, Float>>()
    val single = SplitModel(Branch(Axis.HORIZONTAL, 0.5f, Leaf(a), Leaf(b)), a, mapOf(a to TerminalId(10), b to TerminalId(20)))
    setContent {
      SplitView(single, Color.Gray, PaneMinimum(10f, 10f), { path, ratio -> resized += path to ratio }, Modifier.size(400.dp, 200.dp)) { tab, _, _, _, modifier ->
        Box(modifier.testTag("pane-${tab.value}"))
      }
    }
    onNodeWithTag("split-border").performMouseInput {
      moveTo(center)
      press()
      moveBy(Offset(-100f * density, 0f))
      release()
    }
    waitForIdle()
    assertEquals(1, resized.size)
    assertEquals(emptyList(), resized.single().first)
    assertTrue(resized.single().second in 0.24f..0.26f, "${resized.single().second}")
  }
}
