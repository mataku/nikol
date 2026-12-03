package io.github.mataku.nikol.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

/** A git branch: a trunk with a second line joining it, drawn to fill the scope. */
internal fun DrawScope.drawBranch(color: Color) {
  val w = size.width
  val h = size.height
  val stroke = w * 0.1f
  val radius = w * 0.11f
  val trunk = w * 0.3f
  val top = Offset(trunk, h * 0.2f)
  val bottom = Offset(trunk, h * 0.8f)
  val tip = Offset(w * 0.72f, h * 0.3f)
  drawLine(color, Offset(trunk, top.y + radius), Offset(trunk, bottom.y - radius), stroke, StrokeCap.Round)
  drawPath(
    Path().apply {
      moveTo(tip.x, tip.y + radius)
      cubicTo(tip.x, h * 0.6f, trunk, h * 0.5f, trunk, h * 0.68f)
    },
    color,
    style = Stroke(stroke, cap = StrokeCap.Round),
  )
  for (center in listOf(top, bottom, tip)) drawCircle(color, radius, center, style = Stroke(stroke))
}
