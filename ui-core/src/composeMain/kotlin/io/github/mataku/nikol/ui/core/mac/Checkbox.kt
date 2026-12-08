package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

private val CheckboxSize = 14.dp
private val CheckboxCorner = 3.dp

@Composable
fun MacCheckbox(checked: Boolean, modifier: Modifier = Modifier) {
  val colors = LocalMacColors.current
  val fill = colors.buttonFill(pressed = false)
  Canvas(modifier.size(CheckboxSize)) {
    val corner = CornerRadius(CheckboxCorner.toPx())
    if (checked) {
      drawRoundRect(colors.accent, cornerRadius = corner)
      val w = size.width
      val h = size.height
      val mark = Path().apply {
        moveTo(w * 0.24f, h * 0.52f)
        lineTo(w * 0.43f, h * 0.70f)
        lineTo(w * 0.76f, h * 0.30f)
      }
      drawPath(mark, Color.White, style = Stroke(1.75.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    } else {
      drawRoundRect(fill, cornerRadius = corner)
      val line = 1.dp.toPx()
      drawRoundRect(colors.border, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), corner, style = Stroke(line))
    }
  }
}
