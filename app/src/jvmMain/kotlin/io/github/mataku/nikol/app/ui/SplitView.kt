package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.chrome.PaneHeaderModel
import io.github.mataku.nikol.app.chrome.SplitModel
import io.github.mataku.nikol.app.chrome.draggedRatio
import io.github.mataku.nikol.app.state.Axis
import io.github.mataku.nikol.app.state.SplitNode
import io.github.mataku.nikol.app.state.SplitSide
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.ui.core.Spacing
import java.awt.Cursor
import kotlin.math.roundToInt

private val BORDER_HANDLE = Spacing.s
private val ACROSS = PointerIcon(Cursor(Cursor.E_RESIZE_CURSOR))
private val UPDOWN = PointerIcon(Cursor(Cursor.N_RESIZE_CURSOR))

/** The smallest size in pixels a pane may be dragged to, across and down. */
data class PaneMinimum(val widthPx: Float, val heightPx: Float)

/**
 * The panes of the tab on screen, each drawn by [pane] with its header and whether it is the focused one.
 * A border follows the pointer while dragged and reports its ratio through [onResize] only when let go, as the sidebar's edge does.
 */
@Composable
fun SplitView(
  model: SplitModel,
  borderColor: Color,
  minimum: PaneMinimum,
  onResize: (path: List<SplitSide>, ratio: Float) -> Unit,
  modifier: Modifier = Modifier,
  pane: @Composable (tab: TabId, terminal: TerminalId, header: PaneHeaderModel, focused: Boolean, modifier: Modifier) -> Unit,
) {
  Box(modifier) {
    SplitNodeView(model.root, emptyList(), model, borderColor, minimum, onResize, pane)
  }
}

@Composable
private fun SplitNodeView(
  node: SplitNode,
  path: List<SplitSide>,
  model: SplitModel,
  borderColor: Color,
  minimum: PaneMinimum,
  onResize: (List<SplitSide>, Float) -> Unit,
  pane: @Composable (TabId, TerminalId, PaneHeaderModel, Boolean, Modifier) -> Unit,
) {
  when (node) {
    is SplitNode.Leaf -> model.terminals[node.tab]?.let { terminal ->
      pane(node.tab, terminal, model.headers[node.tab] ?: PaneHeaderModel(), node.tab == model.focused, Modifier.fillMaxSize())
    }
    is SplitNode.Branch -> BranchView(node, path, model, borderColor, minimum, onResize, pane)
  }
}

@Composable
private fun BranchView(
  node: SplitNode.Branch,
  path: List<SplitSide>,
  model: SplitModel,
  borderColor: Color,
  minimum: PaneMinimum,
  onResize: (List<SplitSide>, Float) -> Unit,
  pane: @Composable (TabId, TerminalId, PaneHeaderModel, Boolean, Modifier) -> Unit,
) {
  val across = node.axis == Axis.HORIZONTAL
  var dragged by remember(node.ratio) { mutableStateOf<Float?>(null) }
  val report by rememberUpdatedState(onResize)
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    val totalPx = with(density) { (if (across) maxWidth else maxHeight).toPx() }
    val minPx = if (across) minimum.widthPx else minimum.heightPx
    val firstPx = (totalPx * (dragged ?: node.ratio)).roundToInt()
    val restPx = (totalPx - firstPx).coerceAtLeast(0f).roundToInt()
    Box(sideOf(across, with(density) { firstPx.toDp() })) {
      SplitNodeView(node.first, path + SplitSide.FIRST, model, borderColor, minimum, onResize, pane)
    }
    Box(Modifier.offset { along(across, firstPx) }.then(sideOf(across, with(density) { restPx.toDp() }))) {
      SplitNodeView(node.second, path + SplitSide.SECOND, model, borderColor, minimum, onResize, pane)
    }
    val handleHalf = with(density) { (BORDER_HANDLE / 2).roundToPx() }
    BorderHandle(
      across,
      borderColor,
      Modifier.offset { along(across, firstPx - handleHalf) }.pointerInput(node.ratio, totalPx, minPx) {
        var moved = 0f
        detectDragGestures(
          onDragStart = { moved = 0f },
          onDragEnd = {
            dragged?.let { report(path, it) }
            dragged = null
          },
          onDragCancel = { dragged = null },
        ) { change, amount ->
          change.consume()
          moved += if (across) amount.x else amount.y
          draggedRatio(node.ratio, moved, totalPx, minPx, minPx)?.let { dragged = it }
        }
      },
    )
  }
}

private fun sideOf(across: Boolean, length: Dp): Modifier = if (across) Modifier.width(length).fillMaxHeight() else Modifier.height(length).fillMaxWidth()

private fun along(across: Boolean, px: Int): IntOffset = if (across) IntOffset(px, 0) else IntOffset(0, px)

@Composable
private fun BorderHandle(across: Boolean, color: Color, modifier: Modifier) {
  Canvas(sideOf(across, BORDER_HANDLE).then(modifier).testTag("split-border").pointerHoverIcon(if (across) ACROSS else UPDOWN)) {
    val line = 1.dp.toPx()
    val (from, to) = if (across) {
      Offset(size.width / 2, 0f) to Offset(size.width / 2, size.height)
    } else {
      Offset(0f, size.height / 2) to Offset(size.width, size.height / 2)
    }
    drawLine(color, from, to, line)
  }
}
