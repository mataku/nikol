package io.github.mataku.nikol.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.decodeToSvgPainter

internal val AGENT_LOGO_SIZE = Spacing.m

internal class LoadedLogo(val painter: Painter, val scale: Float)

// The files are the ones Anthropic's press kit and OpenAI's brand page hand out, byte for byte: both companies forbid altered copies of their marks.
// Codex gets the OpenAI Blossom because OpenAI hands out no Codex mark of its own.
internal object AgentLogos {
  private class Source(val onDark: String, val onLight: String, val scale: Float)

  // The Blossom file keeps its clear space inside the viewBox, so the mark spans 366 of 716 units; cropping the file would alter it, so it is drawn larger instead and the clear space overlaps the row.
  private val sources = mapOf(
    "claude-code" to Source("agent-logos/claude-spark-clay.svg", "agent-logos/claude-spark-clay.svg", 1f),
    "codex" to Source("agent-logos/openai-blossom-white.svg", "agent-logos/openai-blossom-black.svg", 716f / 366f),
  )

  fun load(app: String, density: Density, onDark: Boolean = true): LoadedLogo? {
    val source = sources[app] ?: return null
    val path = if (onDark) source.onDark else source.onLight
    val painter = AgentLogos::class.java.classLoader.getResourceAsStream(path)?.use { it.readBytes().decodeToSvgPainter(density) } ?: return null
    return LoadedLogo(painter, source.scale)
  }
}

@Composable
internal fun AgentLogo(app: String, onDark: Boolean, modifier: Modifier = Modifier) {
  val density = LocalDensity.current
  val logo = remember(app, density, onDark) { AgentLogos.load(app, density, onDark) } ?: return
  Box(modifier.size(AGENT_LOGO_SIZE), contentAlignment = Alignment.Center) {
    Image(logo.painter, contentDescription = null, Modifier.requiredSize(AGENT_LOGO_SIZE * logo.scale))
  }
}
