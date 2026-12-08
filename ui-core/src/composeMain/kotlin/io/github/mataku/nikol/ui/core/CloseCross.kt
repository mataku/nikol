package io.github.mataku.nikol.ui.core

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import io.github.mataku.nikol.ui.core.mac.macTap

private val CLOSE_SIZE = Spacing.l
private const val ARM_SHARE = 3.5f / 16f
private const val STROKE_SHARE = 1.3f / 16f

/** The cross that closes a pane or a side lens. */
// Taps go through macTap rather than macClickable: a clickable is focusable and could keep the focus away from the terminal.
@Composable
fun CloseCross(color: Color, onClose: () -> Unit, modifier: Modifier = Modifier, size: Dp = CLOSE_SIZE) {
  Canvas(modifier.size(size).macTap(onClose)) {
    val center = Offset(this.size.width / 2, this.size.height / 2)
    val arm = this.size.minDimension * ARM_SHARE
    val stroke = this.size.minDimension * STROKE_SHARE
    drawLine(color, center - Offset(arm, arm), center + Offset(arm, arm), stroke, StrokeCap.Round)
    drawLine(color, center + Offset(-arm, arm), center + Offset(arm, -arm), stroke, StrokeCap.Round)
  }
}
