package io.github.mataku.nikol.ui.core.mac

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val RingWidth = 3.dp
private val RingRadius = 6.dp

/**
 * The ring macOS draws around the control that has the keyboard, in the theme's outline color. It lies outside the control, [outsetX] and [outsetY] away from its bounds,
 * which a field without an outline of its own needs so that the ring does not touch its text; the space it covers is the caller's to leave.
 */
internal fun Modifier.focusRing(focused: Boolean, colors: MacColors, outsetX: Dp = 0.dp, outsetY: Dp = outsetX): Modifier {
  if (!focused) return this
  val color = colors.focusOutline.copy(alpha = 0.5f)
  return drawBehind {
    val width = RingWidth.toPx()
    val x = outsetX.toPx() + width / 2
    val y = outsetY.toPx() + width / 2
    val radius = RingRadius.toPx() + (x + y) / 2
    drawRoundRect(color, Offset(-x, -y), Size(size.width + 2 * x, size.height + 2 * y), CornerRadius(radius, radius), Stroke(width))
  }
}

/** Whether a control got the keyboard by a key, such as Tab, rather than by the press that clicks it. */
internal class KeyboardFocus {
  var shown by mutableStateOf(false)
    private set
  private var pressed = false

  fun pressed() {
    pressed = true
  }

  fun focusChanged(focused: Boolean) {
    // A control that already shows its ring keeps it through a click.
    shown = focused && (shown || !pressed)
    if (!focused) pressed = false
  }
}

/**
 * Reports to [focus] how the control after this modifier gets the keyboard. A click gives a button the keyboard as Tab does, but macOS rings only the control the keys moved to,
 * so the press is seen here, on its way down to the control.
 */
internal fun Modifier.keyboardFocus(focus: KeyboardFocus): Modifier =
  pointerInput(focus) {
    awaitPointerEventScope {
      while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) focus.pressed()
    }
  }.onFocusChanged { focus.focusChanged(it.isFocused) }
