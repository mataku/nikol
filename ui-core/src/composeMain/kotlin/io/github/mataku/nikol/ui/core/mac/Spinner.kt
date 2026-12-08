package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

private const val SPIN_STEP_MS = 125L
private const val SPIN_STEP_DEGREES = 45f

/** Counts a spinner's steps, one every 125 ms while [running]; rings shown together share one count, so that one timer turns them all. */
@Composable
fun rememberSpinSteps(running: Boolean = true): IntState {
  val steps = remember { mutableIntStateOf(0) }
  if (running) {
    LaunchedEffect(Unit) {
      while (true) {
        delay(SPIN_STEP_MS)
        steps.intValue++
      }
    }
  }
  return steps
}

/** A [track] ring with a quarter arc in [color], turned 45 degrees for each of [steps]; [strokeRatio] is the line's width over the ring's. */
@Composable
fun SpinnerRing(steps: IntState, color: Color, track: Color, strokeRatio: Float, modifier: Modifier = Modifier) {
  // Turned by the layer, which reads steps only while drawing: the ring is not redrawn and nothing around it is recomposed on each step.
  Canvas(modifier.graphicsLayer { rotationZ = steps.intValue * SPIN_STEP_DEGREES }) {
    val stroke = size.minDimension * strokeRatio
    val topLeft = Offset(stroke / 2, stroke / 2)
    val ring = Size(size.width - stroke, size.height - stroke)
    drawArc(track, 0f, 360f, false, topLeft, ring, style = Stroke(stroke))
    drawArc(color, -90f, 90f, false, topLeft, ring, style = Stroke(stroke, cap = StrokeCap.Round))
  }
}
