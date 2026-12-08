package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.chrome.agentIcon
import io.github.mataku.nikol.ui.core.interfaceFontFamily
import org.jetbrains.compose.resources.decodeToSvgPainter

// 14dp rather than a multiple of 4: at 12dp the letters were hard to read, and 16dp crowded the sidebar's lines.
internal val AGENT_ICON_SIZE = 14.dp

val LocalAgentIcons = staticCompositionLocalOf<Map<String, Painter>> { emptyMap() }

// Decoded once for the window rather than in each AgentIconView: the sidebar, the tabs and the menu show the same icon many times, and a sidebar row scrolled back into view would decode it again.
@Composable
fun rememberAgentIcons(svgs: Map<String, String>): Map<String, Painter> {
  val density = LocalDensity.current
  return remember(svgs, density) {
    svgs.mapNotNull { (app, svg) -> runCatching { svg.encodeToByteArray().decodeToSvgPainter(density) }.getOrNull()?.let { app to it } }.toMap()
  }
}

// Not Corners.control: the corner is part of the 14dp icon's own shape, a quarter of its size, rather than a control's.
@Suppress("SpacingLiteral")
private val ICON_SHAPE = RoundedCornerShape(3.5.dp)

// The letters use the bundled font at a size in dp, not the interface font settings: a wide family or a larger size would push them out of the square.
// requiredSize rather than size: the new tab menu's icon slot is as tall as a line of text, under 16dp at small interface sizes, and would squash the square.
@Composable
internal fun AgentIconView(app: String, modifier: Modifier = Modifier) {
  val icon = agentIcon(app) ?: return
  val painter = LocalAgentIcons.current[app]
  if (painter != null) {
    Image(painter, contentDescription = null, modifier.requiredSize(AGENT_ICON_SIZE))
    return
  }
  val fontSize = with(LocalDensity.current) { 8.dp.toSp() }
  Box(modifier.requiredSize(AGENT_ICON_SIZE).background(Color(icon.fill), ICON_SHAPE), contentAlignment = Alignment.Center) {
    BasicText(
      icon.label,
      style = TextStyle(color = Color(icon.text), fontSize = fontSize, fontWeight = FontWeight.Bold, fontFamily = interfaceFontFamily(null)),
      maxLines = 1,
      softWrap = false,
    )
  }
}
