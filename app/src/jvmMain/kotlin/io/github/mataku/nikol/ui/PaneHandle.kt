package io.github.mataku.nikol.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import java.awt.Cursor
import kotlin.math.roundToInt

val PANE_HANDLE_WIDTH = Spacing.s

private val RESIZE_ICON = PointerIcon(Cursor(Cursor.E_RESIZE_CURSOR))

/**
 * The edge between a pane and the terminal: dragging it reports the width the pane asks for in dp, and [onRelease] when the drag ends.
 * A pane on the right of the terminal has its edge on its left, so it [growsLeft].
 */
@Composable
fun PaneHandle(width: () -> Int, growsLeft: Boolean, onResize: (Int) -> Unit, onRelease: () -> Unit, modifier: Modifier = Modifier) {
  val current by rememberUpdatedState(width)
  val resize by rememberUpdatedState(onResize)
  val release by rememberUpdatedState(onRelease)
  Box(
    modifier.testTag("pane-handle").pointerHoverIcon(RESIZE_ICON).pointerInput(Unit) {
      var start = 0
      var moved = 0f
      detectHorizontalDragGestures(
        onDragStart = {
          start = current()
          moved = 0f
        },
        onDragEnd = { release() },
        onDragCancel = { release() },
      ) { change, amount ->
        change.consume()
        moved += amount
        val delta = moved.toDp().value.roundToInt()
        resize(if (growsLeft) start - delta else start + delta)
      }
    },
  )
}

/** A width in dp read while laying out, so that a change of it moves the layout without recomposing. */
fun Modifier.widthDp(width: () -> Int): Modifier = layout { measurable, constraints ->
  val px = width().dp.roundToPx()
  val placeable = measurable.measure(constraints.copy(minWidth = px, maxWidth = px))
  layout(px, placeable.height) { placeable.place(0, 0) }
}
