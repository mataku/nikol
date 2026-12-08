package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class TooltipTest {
  @Test
  fun theTextShowsOnlyAfterThePointerRests() = runComposeUiTest {
    mainClock.autoAdvance = false
    setContent {
      MacTooltip("Docker", TextStyle(), Color.White, Color.Gray) { Box(Modifier.size(40.dp).testTag("button")) }
    }
    onNodeWithTag("button").performMouseInput { moveTo(center) }
    mainClock.advanceTimeBy(100)
    onNodeWithText("Docker").assertDoesNotExist()
    mainClock.advanceTimeBy(600)
    onNodeWithText("Docker").assertExists()
  }
}
