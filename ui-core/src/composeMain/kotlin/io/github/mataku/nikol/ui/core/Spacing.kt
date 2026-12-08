package io.github.mataku.nikol.ui.core

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object Spacing {
  val xs = 4.dp
  val s = 8.dp
  val m = 12.dp
  val l = 16.dp
  val xl = 24.dp
  val xxl = 32.dp

  fun grid(steps: Int): Dp = (steps * 4).dp
}

// The control radius stays at 6dp rather than a multiple of 4: a radius is not spacing, and 6dp is close to macOS buttons and list rows.
object Corners {
  val control = 6.dp
  val surface = 8.dp
  val controlShape = RoundedCornerShape(control)
  val surfaceShape = RoundedCornerShape(surface)
}
