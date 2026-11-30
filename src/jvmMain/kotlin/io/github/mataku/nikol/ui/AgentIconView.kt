package io.github.mataku.nikol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.chrome.agentIcon

internal val AGENT_ICON_SIZE = Spacing.l

private val ICON_SHAPE = RoundedCornerShape(4.dp)

// The letters use the bundled font at a size in dp, not the interface font settings: a wide family or a larger size would push them out of the square.
// requiredSize rather than size: the new tab menu's icon slot is as tall as a line of text, under 16dp at small interface sizes, and would squash the square.
@Composable
internal fun AgentIconView(app: String, modifier: Modifier = Modifier) {
  val icon = agentIcon(app) ?: return
  val fontSize = with(LocalDensity.current) { 9.dp.toSp() }
  Box(modifier.requiredSize(AGENT_ICON_SIZE).background(Color(icon.fill), ICON_SHAPE), contentAlignment = Alignment.Center) {
    BasicText(
      icon.label,
      style = TextStyle(color = Color(icon.text), fontSize = fontSize, fontWeight = FontWeight.Bold, fontFamily = interfaceFontFamily(null)),
      maxLines = 1,
      softWrap = false,
    )
  }
}
