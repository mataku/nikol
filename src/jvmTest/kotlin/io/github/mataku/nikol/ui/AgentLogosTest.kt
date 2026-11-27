package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import org.jetbrains.skia.Bitmap
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class AgentLogosTest {
  private val density = Density(2f)

  @Test
  fun claudeCodeAndCodexHaveALogo() {
    for (app in listOf("claude-code", "codex")) {
      val logo = assertNotNull(AgentLogos.load(app, density), app)
      assertTrue(logo.painter.intrinsicSize.width > 0f && logo.painter.intrinsicSize.height > 0f, app)
    }
  }

  @Test
  fun otherProgramsHaveNone() {
    assertNull(AgentLogos.load("cargo", density))
  }

  @Test
  fun bothMarksAreDrawnAtAboutTheSameWidth() {
    val claude = drawnWidth("claude-code")
    val codex = drawnWidth("codex")
    assertTrue(abs(claude - codex) <= claude / 5, "claude $claude px, codex $codex px")
  }

  private fun drawnWidth(app: String): Int {
    val scene = ImageComposeScene(96, 96, Density(4f)) {
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { AgentLogo(app) }
    }
    try {
      val bitmap = Bitmap.makeFromImage(scene.render())
      val columns = (0 until bitmap.width).filter { x -> (0 until bitmap.height).any { y -> bitmap.getColor(x, y) ushr 24 > 0x80 } }
      return columns.last() - columns.first() + 1
    } finally {
      scene.close()
    }
  }
}
