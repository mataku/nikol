package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.settings.core.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@OptIn(ExperimentalTestApi::class)
class FocusRingTest {
  private val ground = Color(0xFF202020)

  private fun show(actions: ComposeUiTest.() -> Unit) = runComposeUiTest {
    setContent {
      CompositionLocalProvider(LocalMacColors provides MacColors.from(Theme.DEFAULT)) {
        Column(Modifier.testTag("ground").background(ground).padding(20.dp).width(200.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
          MacTextField("", {}, "outlined")
          MacTextField("", {}, "plain", outlined = false)
          MacPushButton("Show in Finder", {}, Modifier.testTag("button"))
        }
      }
    }
    actions()
  }

  /** The color [outside] dp above the top edge of the control around [tag]'s node, at its middle. */
  private fun ComposeUiTest.above(tag: String, outside: Float): Color {
    val bounds = onNodeWithTag(tag).getBoundsInRoot()
    val map = onNodeWithTag("ground").captureToImage().toPixelMap()
    val scale = map.width / 240f
    val at = Offset((bounds.left.value + bounds.right.value) / 2 * scale, (bounds.top.value - outside) * scale)
    return map[at.x.toInt(), at.y.toInt()]
  }

  @Test
  fun theFieldWithTheKeyboardHasARingAndLosesItWithTheKeyboard() = show {
    assertEquals(ground, above("outlined", 6f))
    onNodeWithTag("outlined").performClick()
    waitForIdle()
    assertNotEquals(ground, above("outlined", 6f))
    onNodeWithTag("plain").performClick()
    waitForIdle()
    assertEquals(ground, above("outlined", 6f))
    assertNotEquals(ground, above("plain", 5f))
  }

  @Test
  fun aButtonHasARingOnceTabReachesItButNotAfterAClick() = show {
    onNodeWithTag("button").performClick()
    waitForIdle()
    assertEquals(ground, above("button", 2f))
    onNodeWithTag("plain").performClick()
    onNodeWithTag("plain").performKeyInput { pressKey(Key.Tab) }
    waitForIdle()
    assertNotEquals(ground, above("button", 2f))
  }
}
