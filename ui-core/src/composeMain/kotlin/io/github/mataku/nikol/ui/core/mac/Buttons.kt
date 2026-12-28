package io.github.mataku.nikol.ui.core.mac

import io.github.mataku.nikol.ui.core.Spacing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val ChevronWidth = 7.dp
private val ChevronHeight = 4.dp
private val ChevronStroke = 1.2.dp

// Larger than the popup button's: beside a header it marks what a click does, where the popup's only hints at a menu.
private val DisclosureChevronWidth = 9.dp
private val DisclosureChevronHeight = 5.dp
private val DisclosureChevronStroke = 1.5.dp

@Composable
fun MacPushButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  PushButton(text, onClick, prominent = false, modifier)
}

@Composable
internal fun PushButton(text: String, onClick: () -> Unit, prominent: Boolean, modifier: Modifier = Modifier) {
  val colors = LocalMacColors.current
  val interactionSource = remember { MutableInteractionSource() }
  val pressed by interactionSource.collectIsPressedAsState()
  val fill = if (prominent) colors.accentButtonFill(pressed) else colors.buttonFill(pressed)
  val focus = remember { KeyboardFocus() }
  Box(
    modifier = modifier
      .height(24.dp)
      .keyboardFocus(focus)
      .focusRing(focus.shown, colors, 1.dp)
      .buttonSurface(colors, fill)
      .macClickable(interactionSource, role = Role.Button, onClick = onClick)
      .padding(horizontal = Spacing.m),
    contentAlignment = Alignment.Center,
  ) {
    BasicText(text = text, maxLines = 1, style = TextStyle(color = if (prominent) colors.onAccent else colors.text, fontSize = 13.sp))
  }
}

@Composable
fun MacPopupButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
  val colors = LocalMacColors.current
  val interactionSource = remember { MutableInteractionSource() }
  val pressed by interactionSource.collectIsPressedAsState()
  Row(
    modifier = modifier
      .width(220.dp)
      .height(24.dp)
      .buttonSurface(colors, colors.buttonFill(pressed))
      .macClickable(interactionSource, enabled = enabled, role = Role.Button, onClick = onClick)
      .padding(start = Spacing.m, end = Spacing.s),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    BasicText(
      text = text,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      style = TextStyle(color = if (enabled) colors.text else colors.mutedText, fontSize = 13.sp),
      modifier = Modifier.weight(1f),
    )
    PopupChevrons(colors.mutedText)
  }
}

@Composable
private fun PopupChevrons(color: Color) {
  Canvas(Modifier.padding(start = Spacing.s).size(width = ChevronWidth, height = ChevronHeight * 2 + 2.dp)) {
    val height = ChevronHeight.toPx()
    chevron(color, top = 0f, bottom = height, pointsDown = false)
    chevron(color, top = size.height - height, bottom = size.height, pointsDown = true)
  }
}

/** The popup button's chevron shape, larger and on its own, pointing down when [open] and right otherwise, as a disclosure's is in macOS. */
@Composable
fun MacDisclosureChevron(open: Boolean, color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier.size(DisclosureChevronWidth)) {
    val top = (size.height - DisclosureChevronHeight.toPx()) / 2
    rotate(if (open) 0f else -90f) {
      chevron(color, top = top, bottom = top + DisclosureChevronHeight.toPx(), pointsDown = true, stroke = DisclosureChevronStroke.toPx())
    }
  }
}

private fun DrawScope.chevron(color: Color, top: Float, bottom: Float, pointsDown: Boolean, stroke: Float = ChevronStroke.toPx()) {
  val inset = 0.5f * stroke
  val edgeY = if (pointsDown) top + inset else bottom - inset
  val tipY = if (pointsDown) bottom - inset else top + inset
  drawLine(color, Offset(inset, edgeY), Offset(size.width / 2, tipY), stroke, StrokeCap.Round)
  drawLine(color, Offset(size.width / 2, tipY), Offset(size.width - inset, edgeY), stroke, StrokeCap.Round)
}
