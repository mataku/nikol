package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ClickableTest {
  @Test
  fun aRowLooksTheSameWhenThePointerIsOverIt() = runComposeUiTest {
    var clicks = 0
    setContent {
      Box(Modifier.testTag("row").size(40.dp).background(Color.White).macClickable { clicks++ })
    }
    val before = onNodeWithTag("row").captureToImage().toPixelMap()
    onNodeWithTag("row").performMouseInput { moveTo(center) }
    waitForIdle()
    val after = onNodeWithTag("row").captureToImage().toPixelMap()
    assertEquals(before[20, 20], after[20, 20])
    onNodeWithTag("row").performClick()
    assertEquals(1, clicks)
  }
}
