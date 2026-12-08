package io.github.mataku.nikol.ui.core.mac

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/** A popup that takes the keyboard while open and closes on a click outside or Escape. Draw its content on [popupSurface]. */
@Composable
fun MacPopup(onDismiss: () -> Unit, offset: IntOffset = IntOffset.Zero, focusable: Boolean = true, content: @Composable () -> Unit) {
  Popup(offset = offset, onDismissRequest = onDismiss, properties = PopupProperties(focusable = focusable), content = content)
}

/** The surface of a popup: a shadow, the popup fill and a hairline border on the floating-surface corners. */
fun Modifier.popupSurface(colors: MacColors): Modifier =
  shadow(12.dp, PopupShape, clip = false)
    .clip(PopupShape)
    .background(colors.popupFill())
    .border(0.5.dp, colors.border, PopupShape)
