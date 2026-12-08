package io.github.mataku.nikol.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

private val PROMPT_ARM = 3.dp

/** A shell prompt's chevron, the mark of a tab or pane that runs no agent, centred on [center]. */
internal fun DrawScope.drawPrompt(color: Color, center: Offset) {
  val arm = PROMPT_ARM.toPx()
  val tip = Offset(center.x + arm / 2, center.y)
  val stroke = 1.5.dp.toPx()
  drawLine(color, tip - Offset(arm, arm), tip, stroke, StrokeCap.Round)
  drawLine(color, tip - Offset(arm, -arm), tip, stroke, StrokeCap.Round)
}
