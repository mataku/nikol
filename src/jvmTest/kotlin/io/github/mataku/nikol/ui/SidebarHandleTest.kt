package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SidebarHandleTest {
  @Test
  fun draggingTheEdgeAsksForTheWidthItWasMovedTo() = runComposeUiTest {
    val asked = ArrayList<Int>()
    var released = 0
    setContent { SidebarHandle({ 240 }, { asked += it }, { released++ }, Modifier.size(8.dp, 200.dp)) }
    onNodeWithTag("sidebar-handle").performMouseInput {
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
}
