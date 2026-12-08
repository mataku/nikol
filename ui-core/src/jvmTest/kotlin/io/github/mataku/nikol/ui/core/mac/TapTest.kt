package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TapTest {
  @Test
  fun aTapRunsTheCallbackOfTheLatestComposition() = runComposeUiTest {
    val tapped = ArrayList<String>()
    var name by mutableStateOf("first")
    setContent {
      val current = name
      Box(Modifier.size(40.dp).testTag("target").macTap { tapped += current })
    }
    onNodeWithTag("target").performClick()
    name = "second"
    waitForIdle()
    onNodeWithTag("target").performClick()
    assertEquals(listOf("first", "second"), tapped)
  }

  @Test
  fun aTapOnWhatBlocksTapsDoesNotReachWhatLiesUnder() = runComposeUiTest {
    var under = 0
    setContent {
      Box(Modifier.size(40.dp).macTap { under++ }) {
        Box(Modifier.size(40.dp).testTag("cover").blocksTaps())
      }
    }
    onNodeWithTag("cover").performClick()
    assertEquals(0, under)
  }
}
