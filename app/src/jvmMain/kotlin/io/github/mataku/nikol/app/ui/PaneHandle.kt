package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import io.github.mataku.nikol.ui.core.Spacing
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
// Not `layout { }`, whose new lambda on every call makes the Modifier unequal to the last one and recomposes the pane on every change of the state.
fun Modifier.widthDp(width: () -> Int): Modifier = this then WidthDpElement(width)

private data class WidthDpElement(val width: () -> Int) : ModifierNodeElement<WidthDpNode>() {
  override fun create() = WidthDpNode(width)

  override fun update(node: WidthDpNode) {
    node.width = width
  }
}

private class WidthDpNode(var width: () -> Int) : Modifier.Node(), LayoutModifierNode {
  override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
    val px = width().dp.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = px, maxWidth = px))
    return layout(px, placeable.height) { placeable.place(0, 0) }
  }
}
