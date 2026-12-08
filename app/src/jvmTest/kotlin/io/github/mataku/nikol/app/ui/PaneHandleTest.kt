package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.unit.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class PaneHandleTest {
  @Test
  fun draggingTheEdgeAsksForTheWidthItWasMovedTo() = runComposeUiTest {
    val asked = ArrayList<Int>()
    var released = 0
    setContent { PaneHandle({ 240 }, growsLeft = false, { asked += it }, { released++ }, Modifier.size(8.dp, 200.dp)) }
    onNodeWithTag("pane-handle").performMouseInput {
      moveTo(Offset(4f, 100f))
      press()
      moveBy(Offset(30f, 0f))
      moveBy(Offset(-50f, 0f))
      release()
    }
    waitForIdle()
    val px = density.density
    assertEquals(240 + Math.round(-20 / px), asked.last())
    assertEquals(1, released)
  }

  @Test
  fun aPaneOnTheRightGrowsWhenItsEdgeMovesLeft() = runComposeUiTest {
    val asked = ArrayList<Int>()
    setContent { PaneHandle({ 280 }, growsLeft = true, { asked += it }, {}, Modifier.size(8.dp, 200.dp)) }
    onNodeWithTag("pane-handle").performMouseInput {
      moveTo(Offset(4f, 100f))
      press()
      moveBy(Offset(-40f, 0f))
      release()
    }
    waitForIdle()
    assertEquals(280 + Math.round(40 / density.density), asked.last())
  }
}

@OptIn(ExperimentalTestApi::class)
class WidthDpTest {
  @Test
  fun aPaneGivenTheSameWidthFunctionIsNotRecomposedWhenItsParentIs() = runComposeUiTest {
    var tick by mutableStateOf(0)
    val compositions = AtomicInteger()
    val width = { 120 }
    setContent {
      BasicText("$tick")
      Counted(Modifier.widthDp(width), compositions)
    }
    waitForIdle()
    tick++
    waitForIdle()
    assertEquals(1, compositions.get())
  }

  @Test
  fun thePaneFollowsItsWidthWithoutRecomposing() = runComposeUiTest {
    var width by mutableStateOf(100)
    val compositions = AtomicInteger()
    setContent { Counted(Modifier.widthDp { width }, compositions) }
    assertEquals(100.dp, onNodeWithTag("counted").getBoundsInRoot().width)
    width = 160
    waitForIdle()
    assertEquals(160.dp, onNodeWithTag("counted").getBoundsInRoot().width)
    assertEquals(1, compositions.get())
  }
}

@Composable
private fun Counted(modifier: Modifier, compositions: AtomicInteger) {
  SideEffect { compositions.incrementAndGet() }
  Box(modifier.height(10.dp).testTag("counted"))
}
