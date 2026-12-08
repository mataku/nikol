package io.github.mataku.nikol.app.ui

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.settings.core.terminal.Theme
import org.jetbrains.skia.Bitmap
import kotlin.test.Test
import kotlin.test.assertTrue

class TitleBarTest {
  private fun drawnColumns(height: Dp): List<Int> {
    val scene = ImageComposeScene(200, 32, Density(1f)) { AppName(height, 70.dp, Theme.DEFAULT) }
    try {
      val bitmap = Bitmap.makeFromImage(scene.render())
      return (0 until bitmap.width).filter { x -> (0 until bitmap.height).any { y -> bitmap.getColor(x, y) ushr 24 != 0 } }
    } finally {
      scene.close()
    }
  }

  @Test
  fun theNameStartsRightOfTheTrafficLights() {
    val drawn = drawnColumns(TITLE_BAR_HEIGHT)
    assertTrue(drawn.isNotEmpty() && drawn.first() >= 74, "first drawn column ${drawn.firstOrNull()}")
  }

  @Test
  fun withoutACustomTitleBarNothingIsDrawn() {
    assertTrue(drawnColumns(0.dp).isEmpty())
  }
}
