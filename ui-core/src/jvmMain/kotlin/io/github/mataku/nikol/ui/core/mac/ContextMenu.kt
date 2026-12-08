package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ContextMenuRepresentation
import androidx.compose.foundation.ContextMenuState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.Spacing

private val MENU_MIN_WIDTH = Spacing.grid(40)

class MacContextMenuRepresentation(private val colors: MacColors) : ContextMenuRepresentation {
  @Composable
  override fun Representation(state: ContextMenuState, items: () -> List<ContextMenuItem>) {
    val open = state.status as? ContextMenuState.Status.Open ?: return
    val close = { state.status = ContextMenuState.Status.Closed }
    val point = IntOffset(open.rect.center.x.toInt(), open.rect.center.y.toInt())
    val position = remember(point) { PointPosition(point) }
    Popup(
      popupPositionProvider = position,
      onDismissRequest = close,
      properties = PopupProperties(focusable = true),
      onKeyEvent = { event ->
        (event.type == KeyEventType.KeyDown && event.key == Key.Escape).also { if (it) close() }
      },
    ) {
      Column(
        Modifier
          .testTag("context-menu")
          .width(IntrinsicSize.Max)
          .widthIn(min = MENU_MIN_WIDTH)
          .popupSurface(colors)
          .padding(vertical = Spacing.xs),
      ) {
        items().forEach { item ->
          MenuItemRow(item.label, colors) {
            close()
            item.onClick()
          }
        }
      }
    }
  }
}

@Composable
private fun MenuItemRow(label: String, colors: MacColors, onClick: () -> Unit) {
  var lit by remember { mutableStateOf(false) }
  val type = LocalInterfaceText.current
  MacMenuRow(lit, colors, onHover = { lit = it }, onClick = onClick) {
    BasicText(label, style = type.style(type.type.body, colors.menuText(lit)), maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

private class PointPosition(private val point: IntOffset) : PopupPositionProvider {
  override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
    contextMenuPosition(anchorBounds.topLeft + point, windowSize, popupContentSize)
}

// Flipped to the other side of the pointer rather than only pushed in, so that the menu never covers the point that was clicked.
internal fun contextMenuPosition(pointer: IntOffset, window: IntSize, menu: IntSize): IntOffset {
  fun along(at: Int, size: Int, room: Int): Int = (if (at + size > room) at - size else at).coerceIn(0, maxOf(0, room - size))
  return IntOffset(along(pointer.x, menu.width, window.width), along(pointer.y, menu.height, window.height))
}
