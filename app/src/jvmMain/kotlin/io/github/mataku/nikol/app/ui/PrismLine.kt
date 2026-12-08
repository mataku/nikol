package io.github.mataku.nikol.app.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val PRISM_PINK = Color(0xFFFF2BD6)
private val PRISM_CYAN = Color(0xFF00E5FF)
private val PRISM_LINE_WIDTH = 2.dp

// The same two colors on every theme rather than colors from the theme: the line is nikol's mark, taken from the app icon.
internal fun Modifier.prismLineBelow(): Modifier = drawWithCache {
  val brush = Brush.horizontalGradient(listOf(PRISM_PINK, PRISM_CYAN))
  val line = PRISM_LINE_WIDTH.toPx()
  val y = size.height - line / 2
  onDrawWithContent {
    drawContent()
    drawLine(brush, Offset(0f, y), Offset(size.width, y), line)
  }
}
