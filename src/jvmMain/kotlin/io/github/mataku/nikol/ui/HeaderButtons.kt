package io.github.mataku.nikol.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.mod.ModButton
import io.github.mataku.nikol.mod.ModNode
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.Theme

private val BUTTON_HEIGHT = Spacing.grid(6)
private const val ICON_SIZE = 14
private val BADGE_SIZE = 6.dp

data class HeaderButton(val id: String, val button: ModButton, val selected: Boolean, val command: Command, val isPopup: Boolean, val badge: Boolean = false)

@Composable
fun HeaderButtons(
  buttons: List<HeaderButton>,
  theme: Theme,
  text: TextStyle,
  height: Dp,
  onCommand: (Command) -> Unit,
  onBounds: (String, Rect?) -> Unit = { _, _ -> },
  modifier: Modifier = Modifier,
) {
  Row(modifier.height(height).padding(end = Spacing.s), horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
    for (button in buttons) {
      key(button.id) { HeaderButtonView(button, theme, text, onCommand, onBounds) }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HeaderButtonView(button: HeaderButton, theme: Theme, text: TextStyle, onCommand: (Command) -> Unit, onBounds: (String, Rect?) -> Unit) {
  val colors = ModColors(theme)
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val fill = colors.of("fg").copy(alpha = if (button.selected) 0.12f else if (hovered) 0.06f else 0f)
  DisposableEffect(button.id) { onDispose { onBounds(button.id, null) } }
  val content: @Composable () -> Unit = {
    Row(
      Modifier
        .height(BUTTON_HEIGHT)
        .titleBarClientRegion("header-${button.id}")
        .then(if (button.isPopup) Modifier.onGloballyPositioned { onBounds(button.id, it.boundsInRoot()) } else Modifier)
        .background(fill, Corners.controlShape)
        .hoverable(hover)
        .pointerInput(button.command) { detectTapGestures { onCommand(button.command) } }
        .then(if (button.badge) Modifier.drawWithContent { drawContent(); drawBadge(colors.of("status.done")) } else Modifier)
        .padding(horizontal = Spacing.s)
        .testTag("header-button-${button.id}"),
      horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      button.button.icon?.let { NodeView(ModNode.Icon(it, size = ICON_SIZE, color = "dim", svg = button.button.svg), colors, text, {}) }
      button.button.label?.let { BasicText(it, style = text.copy(color = text.color.copy(alpha = 0.8f)), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
  }
  val tooltip = button.button.tooltip
  if (tooltip == null) {
    content()
  } else {
    TooltipArea(
      tooltip = {
        BasicText(
          tooltip,
          style = text.copy(fontSize = LocalInterfaceText.current.type.note.sp),
          modifier = Modifier.background(colors.background, Corners.surfaceShape).border(1.dp, colors.of("fg").copy(alpha = 0.18f), Corners.surfaceShape).padding(horizontal = Spacing.s, vertical = Spacing.xs),
        )
      },
      delayMillis = 500,
    ) { content() }
  }
}

private fun DrawScope.drawBadge(color: Color) {
  val radius = BADGE_SIZE.toPx() / 2
  drawCircle(color, radius, Offset(size.width - radius - 1.dp.toPx(), radius + Spacing.xs.toPx()))
}
