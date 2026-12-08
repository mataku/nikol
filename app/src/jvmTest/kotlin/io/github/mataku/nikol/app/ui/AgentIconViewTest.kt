package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.chrome.agentIcon
import io.github.mataku.nikol.settings.core.InterfaceType
import io.github.mataku.nikol.ui.core.InterfaceText
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.opaque
import org.jetbrains.skia.Bitmap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class AgentIconViewTest {
  @Test
  fun eachAgentIsARoundedSquareOfItsColorWithWhiteLetters() {
    for (app in listOf("claude-code", "codex")) {
      val pixels = draw(app)
      val icon = agentIcon(app)!!
      assertTrue(icon.fill in pixels.opaque, "$app fill")
      assertTrue(icon.text in pixels.opaque, "$app letters")
      assertEquals(0, pixels.corner ushr 24, "$app corner")
    }
  }

  @Test
  fun otherProgramsDrawNothing() {
    assertTrue(draw("cargo").opaque.isEmpty())
  }

  @Test
  fun aSlotShorterThanTheIconDoesNotSquashIt() {
    val pixels = draw("codex") { Box(Modifier.size(AGENT_ICON_SIZE, AGENT_ICON_SIZE / 2), contentAlignment = Alignment.Center) { it() } }
    assertEquals(pixels.width, pixels.height)
  }

  @Test
  fun theLettersIgnoreTheInterfaceFontSetting() {
    val bundled = draw("codex")
    val monospace = draw("codex") { CompositionLocalProvider(LocalInterfaceText provides InterfaceText(FontFamily.Monospace, InterfaceType(18))) { it() } }
    assertEquals(bundled.colors, monospace.colors)
  }

  @Test
  fun anSvgOfTheUsersOwnTakesThePlaceOfTheLetters() {
    val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16"><rect width="16" height="16" fill="#00ff00"/></svg>"""
    val pixels = draw("codex") { CompositionLocalProvider(LocalAgentIcons provides rememberAgentIcons(mapOf("codex" to svg))) { it() } }
    assertTrue(0xFF00FF00.toInt() in pixels.opaque, "the svg's green")
    assertTrue(agentIcon("codex")!!.fill !in pixels.opaque, "no letters' fill")
  }

  @Test
  fun anSvgThatCannotBeReadLeavesTheLetters() {
    val pixels = draw("codex") { CompositionLocalProvider(LocalAgentIcons provides rememberAgentIcons(mapOf("codex" to "not svg"))) { it() } }
    assertTrue(agentIcon("codex")!!.fill in pixels.opaque)
  }

  @Test
  fun anSvgOfTheUsersOwnLoadsNoOtherFile() {
    val picture = java.io.File("app/src/jvmMain/resources/icon/nikol.png").absoluteFile
    assertTrue(picture.isFile)
    val svg = """<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 16 16"><image href="${picture.toURI()}" xlink:href="${picture.toURI()}" width="16" height="16"/></svg>"""
    val pixels = draw("codex") { CompositionLocalProvider(LocalAgentIcons provides rememberAgentIcons(mapOf("codex" to svg))) { it() } }
    assertTrue(pixels.opaque.isEmpty(), "drew ${pixels.opaque.size} colors from another file")
  }

  private class Pixels(val corner: Int, val opaque: Set<Int>, val width: Int, val height: Int, val colors: List<Int>)

  private fun draw(app: String, wrap: @Composable (@Composable () -> Unit) -> Unit = { it() }): Pixels {
    val scene = ImageComposeScene(96, 96, Density(4f)) {
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { wrap { AgentIconView(app) } }
    }
    try {
      val bitmap = Bitmap.makeFromImage(scene.render())
      val start = (bitmap.width - (AGENT_ICON_SIZE.value * 4).toInt()) / 2
      val all = (0 until bitmap.width).flatMap { x -> (0 until bitmap.height).map { y -> bitmap.getColor(x, y) } }
      fun inked(x: Int, y: Int) = bitmap.getColor(x, y) ushr 24 > 0x80
      val columns = (0 until bitmap.width).filter { x -> (0 until bitmap.height).any { y -> inked(x, y) } }
      val rows = (0 until bitmap.height).filter { y -> (0 until bitmap.width).any { x -> inked(x, y) } }
      return Pixels(
        corner = bitmap.getColor(start, start),
        opaque = all.filter { it ushr 24 == 0xFF }.toSet(),
        width = columns.lastOrNull()?.minus(columns.first())?.plus(1) ?: 0,
        height = rows.lastOrNull()?.minus(rows.first())?.plus(1) ?: 0,
        colors = all,
      )
    } finally {
      scene.close()
    }
  }
}
