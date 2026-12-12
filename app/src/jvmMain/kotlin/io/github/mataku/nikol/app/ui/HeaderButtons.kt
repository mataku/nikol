package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.lens.core.LensButton
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.app.lens.headerButtonLook
import io.github.mataku.nikol.lens.runtime.ui.LensColors
import io.github.mataku.nikol.lens.runtime.ui.LocalLensHeaderButton
import io.github.mataku.nikol.lens.runtime.ui.withFontSize
import io.github.mataku.nikol.lens.runtime.ui.NodeView
import io.github.mataku.nikol.lens.runtime.ui.SharedSpinSteps
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.Corners
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.MacTooltip
import io.github.mataku.nikol.ui.core.mac.macTap
import io.github.mataku.nikol.ui.core.titleBarClientRegion

private val BUTTON_HEIGHT = Spacing.grid(6)
private const val ICON_SIZE = 14
private val BADGE_SIZE = 6.dp

/** What a header button opens and how it stands: [button] is its manifest's, and [command] opens or closes it. */
data class HeaderButton(val id: String, val button: LensButton?, val selected: Boolean, val command: Command, val isPopup: Boolean, val badge: Boolean = false)

/** The header lens's [tree], and the buttons its `ui.headerButton`s name, by id. */
data class HeaderBar(val tree: LensNode?, val buttons: Map<String, HeaderButton>)

// At most half of the tab bar, so that a header lens with many or wide parts cannot push the tabs out of the window.
private val AT_MOST_HALF = Modifier.layout { measurable, constraints ->
  val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth / 2 else constraints.maxWidth))
  layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** The header lens's parts at the end of the tab bar, with Nikol's own button wherever it placed a `ui.headerButton`. */
@Composable
fun HeaderButtons(
  bar: HeaderBar,
  theme: Theme,
  text: TextStyle,
  height: Dp,
  onCommand: (Command) -> Unit,
  onClick: (String) -> Unit,
  onBounds: (String, Rect?) -> Unit = { _, _ -> },
  modifier: Modifier = Modifier,
) {
  val tree = bar.tree ?: return
  val colors = remember(theme) { LensColors(theme) }
  val buttons by rememberUpdatedState(bar.buttons)
  val command by rememberUpdatedState(onCommand)
  val bounds by rememberUpdatedState(onBounds)
  // Remembered with the look alone, so that a new map of buttons or new callbacks do not make every part of the tree a new value.
  val draw: @Composable (LensNode.HeaderButton, Modifier) -> Unit = remember(colors, text) {
    { node, partModifier -> buttons[node.id]?.let { HeaderButtonView(it, node, colors, text, { command(it) }, { id, rect -> bounds(id, rect) }, partModifier) } }
  }
  CompositionLocalProvider(LocalLensHeaderButton provides draw) {
    SharedSpinSteps(tree) {
      Row(
        modifier.height(height).then(AT_MOST_HALF).clipToBounds().titleBarClientRegion("header").padding(end = Spacing.s).testTag("header"),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        NodeView(tree, colors, text, onClick)
      }
    }
  }
}

@Composable
private fun HeaderButtonView(
  button: HeaderButton,
  node: LensNode.HeaderButton,
  colors: LensColors,
  text: TextStyle,
  onCommand: (Command) -> Unit,
  onBounds: (String, Rect?) -> Unit,
  modifier: Modifier,
) {
  val look = remember(button.button, node) { headerButtonLook(button.button, node) } ?: return
  val hover = remember { MutableInteractionSource() }
  val icon = remember(look) { look.icon?.let { LensNode.Icon(it, size = ICON_SIZE, color = "dim", svg = look.svg) } }
  val hovered by hover.collectIsHoveredAsState()
  val fill = colors.of("fg").copy(alpha = if (button.selected) 0.12f else if (hovered) 0.06f else 0f)
  DisposableEffect(button.id) { onDispose { onBounds(button.id, null) } }
  MacTooltip(look.tooltip, text.copy(fontSize = LocalInterfaceText.current.type.note.sp), colors.background, colors.of("fg").copy(alpha = 0.18f)) {
    Row(
      modifier
        .height(BUTTON_HEIGHT)
        .titleBarClientRegion("header-button-${button.id}")
        .then(if (button.isPopup) Modifier.onGloballyPositioned { onBounds(button.id, it.boundsInRoot()) } else Modifier)
        .background(fill, Corners.controlShape)
        .hoverable(hover)
        .macTap { onCommand(button.command) }
        .then(if (button.badge) Modifier.drawWithContent { drawContent(); drawBadge(colors.of("status.done")) } else Modifier)
        .padding(horizontal = Spacing.s)
        .testTag("header-button-${button.id}"),
      horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      icon?.let { NodeView(it, colors, text, {}) }
      look.label?.let { BasicText(it, style = text.copy(color = text.color.copy(alpha = 0.8f)).withFontSize(node.fontSize), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
  }
}

private fun DrawScope.drawBadge(color: Color) {
  val radius = BADGE_SIZE.toPx() / 2
  drawCircle(color, radius, Offset(size.width - radius - 1.dp.toPx(), radius + Spacing.xs.toPx()))
}
