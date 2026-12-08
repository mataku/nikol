package io.github.mataku.nikol.app.ui

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.settings.core.input.PopupLens
import io.github.mataku.nikol.app.input.keyMap
import io.github.mataku.nikol.settings.core.KeyBinding
import io.github.mataku.nikol.settings.core.terminal.Theme
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class ShortcutListReviewTest {
  private val keys = keyMap(listOf(KeyBinding(null, "tab.create")), listOf(PopupLens("containers", "Containers")))

  private fun ComposeUiTest.shot(directory: String, name: String) {
    waitForIdle()
    ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File(directory, "$name.png"))
  }

  @Test
  fun drawsTheShortcutListForReview() {
    val directory = System.getProperty("nikol.shots") ?: return
    runComposeUiTest {
      setContent { ShortcutList(keys, Theme.DEFAULT, 0.dp) {} }
      shot(directory, "palette-all")
      onNodeWithTag("shortcut-filter").performTextInput("open")
      shot(directory, "palette-popup-and-keyless")
      onNodeWithTag("shortcut-filter").requestFocus().performKeyInput { pressKey(Key.DirectionDown) }
      shot(directory, "palette-second-selected")
      onNodeWithTag("shortcut-filter").performTextInput("zzz")
      shot(directory, "palette-none")
    }
  }
}
