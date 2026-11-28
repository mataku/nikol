package io.github.mataku.nikol.ui

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.FontLoadResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import org.jetbrains.skia.Font
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.Theme

private val TAB_MIN_WIDTH = 80.dp
private val TAB_MAX_WIDTH = 200.dp
private val TAB_HEIGHT = TITLE_BAR_HEIGHT
private val TAB_SHAPE = RoundedCornerShape(topStart = Corners.control, topEnd = Corners.control)
private val NEW_TAB_WIDTH = Spacing.xxl
private val CLOSE_SIZE = Spacing.l
private val CLOSE_ARM = 3.5.dp
private val PLUS_ARM = 5.dp

// Taps go through pointerInput rather than clickable: clickable is focusable and could keep the focus away from the terminal.
@Composable
fun TabBar(state: AppState, theme: Theme, onCommand: (Command) -> Unit, modifier: Modifier = Modifier) {
  val workspace = state.currentWorkspace
  val foreground = Color(opaque(theme.foreground))
  val type = LocalInterfaceText.current
  val text = type.style(type.type.small, foreground)
  val middle = capitalsMiddle(text)
  Box(modifier.background(Color(opaque(theme.chrome)))) {
    if (workspace == null) return@Box
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
      Row(Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState())) {
        for (tab in workspace.tabs) {
          key(tab.id.value) {
            TabItem(
              key = "tab-${tab.id.value}",
              name = "$ ${state.tabName(workspace, tab)}",
              active = tab.id == workspace.activeTab,
              background = Color(opaque(theme.background)),
              text = text,
              middle = middle,
              onSelect = { onCommand(Command.SelectTab(tab.id)) },
              onClose = { onCommand(Command.CloseTab(tab.id)) },
            )
          }
        }
      }
      val plus = foreground.copy(alpha = 0.8f)
      Canvas(
        Modifier
          .width(NEW_TAB_WIDTH)
          .height(TAB_HEIGHT)
          .titleBarClientRegion("tab-new")
          .pointerInput(Unit) { detectTapGestures { onCommand(Command.CreateTab) } },
      ) {
        val center = Offset(size.width / 2, middle.toPx())
        val arm = PLUS_ARM.toPx()
        val stroke = 1.5.dp.toPx()
        drawLine(plus, center - Offset(arm, 0f), center + Offset(arm, 0f), stroke, StrokeCap.Round)
        drawLine(plus, center - Offset(0f, arm), center + Offset(0f, arm), stroke, StrokeCap.Round)
      }
    }
  }
}

@Composable
private fun TabItem(
  key: String,
  name: String,
  active: Boolean,
  background: Color,
  text: TextStyle,
  middle: Dp,
  onSelect: () -> Unit,
  onClose: () -> Unit,
) {
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  ContextMenuArea(items = { listOf(ContextMenuItem("Close Tab", onClose)) }) {
    Row(
      Modifier
        .widthIn(TAB_MIN_WIDTH, TAB_MAX_WIDTH)
        .height(TAB_HEIGHT)
        .titleBarClientRegion(key)
        .background(if (active) background else Color.Transparent, TAB_SHAPE)
        .hoverable(hover)
        .pointerInput(onSelect) { detectTapGestures { onSelect() } }
        .padding(start = Spacing.m, end = Spacing.xs),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      BasicText(
        name,
        style = if (active) text else text.copy(color = text.color.copy(alpha = 0.6f)),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false),
      )
      val shown = active || hovered
      val cross = text.color.copy(alpha = 0.45f)
      Canvas(
        Modifier
          .padding(start = Spacing.s)
          .width(CLOSE_SIZE)
          .height(TAB_HEIGHT)
          .then(if (shown) Modifier.pointerInput(onClose) { detectTapGestures { onClose() } } else Modifier),
      ) {
        if (!shown) return@Canvas
        val center = Offset(size.width / 2, middle.toPx())
        val arm = CLOSE_ARM.toPx()
        val stroke = 1.3.dp.toPx()
        drawLine(cross, center - Offset(arm, arm), center + Offset(arm, arm), stroke, StrokeCap.Round)
        drawLine(cross, center + Offset(-arm, arm), center + Offset(arm, -arm), stroke, StrokeCap.Round)
      }
    }
  }
}

// Drawn rather than typed as glyphs: a glyph sits where its font puts it in the line, which is lower than the middle of the name beside it.
// The middle of the capitals is used instead of the middle of the line box, which also holds room for descenders and so looks high in a name without them.
@Composable
private fun capitalsMiddle(style: TextStyle): Dp {
  val measurer = rememberTextMeasurer()
  val resolver = LocalFontFamilyResolver.current
  val density = LocalDensity.current
  return remember(style, density, resolver) {
    val line = measurer.measure("H", style)
    val typeface = (resolver.resolve(style.fontFamily ?: FontFamily.Default).value as? FontLoadResult)?.typeface
    val capHeight = typeface?.let { Font(it, with(density) { style.fontSize.toPx() }).metrics.capHeight } ?: (line.firstBaseline * CAP_TO_BASELINE)
    with(density) { ((TAB_HEIGHT.toPx() - line.size.height) / 2 + line.firstBaseline - capHeight / 2).toDp() }
  }
}

private const val CAP_TO_BASELINE = 0.7f
