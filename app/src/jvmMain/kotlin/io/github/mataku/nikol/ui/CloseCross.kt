package io.github.mataku.nikol.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.ui.mac.macTap

private val CLOSE_SIZE = Spacing.l
private val CLOSE_ARM = 3.5.dp

/** The cross that closes a pane or a side mod. */
// Taps go through macTap rather than macClickable: a clickable is focusable and could keep the focus away from the terminal.
@Composable
internal fun CloseCross(color: Color, onClose: () -> Unit, modifier: Modifier = Modifier) {
  Canvas(modifier.size(CLOSE_SIZE).macTap(onClose)) {
    val center = Offset(size.width / 2, size.height / 2)
    val arm = CLOSE_ARM.toPx()
    val stroke = 1.3.dp.toPx()
    drawLine(color, center - Offset(arm, arm), center + Offset(arm, arm), stroke, StrokeCap.Round)
    drawLine(color, center + Offset(-arm, arm), center + Offset(arm, -arm), stroke, StrokeCap.Round)
  }
}
