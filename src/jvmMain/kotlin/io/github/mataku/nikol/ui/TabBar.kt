package io.github.mataku.nikol.ui

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.FontLoadResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.offset
import io.github.mataku.nikol.state.TabLabel
import io.github.mataku.nikol.state.orchestratorSummary
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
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
private val TAB_SHAPE = RoundedCornerShape(topStart = Corners.surface, topEnd = Corners.surface)
private val NEW_TAB_WIDTH = Spacing.xxl
private val ICON_SIZE = AGENT_LOGO_SIZE
private val CLOSE_SIZE = ICON_SIZE
private val CLOSE_ARM = 3.5.dp
private val PLUS_ARM = 5.dp
private val PROMPT_ARM = 3.dp

// Taps go through pointerInput rather than clickable: clickable is focusable and could keep the focus away from the terminal.
@Composable
fun TabBar(
  state: AppState,
  theme: Theme,
  onCommand: (Command) -> Unit,
  modifier: Modifier = Modifier,
  buttons: List<HeaderButton> = emptyList(),
  onButtonBounds: (String, Rect?) -> Unit = { _, _ -> },
) {
  val workspace = state.currentWorkspace
  val foreground = Color(opaque(theme.foreground))
  val type = LocalInterfaceText.current
  val text = type.style(type.type.small, foreground)
  val middle = capitalsMiddle(text)
  Box(modifier.background(Color(opaque(theme.chrome)))) {
    if (workspace == null) return@Box
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
      // Not a spacer between the tabs and the buttons: with two weights the tabs would be held to half of the width.
      Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
      Row(Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState())) {
        val tabs = state.barTabs(workspace)
        tabs.forEachIndexed { index, tab ->
          key(tab.id.value) {
            val previous = tabs.getOrNull(index - 1)
            TabItem(
              key = "tab-${tab.id.value}",
              label = state.tabLabel(workspace, tab),
              active = tab.id == workspace.activeTab,
              separated = previous != null && previous.id != workspace.activeTab && tab.id != workspace.activeTab,
              background = Color(opaque(theme.background)),
              text = text,
              middle = middle,
              onDark = theme.isDark,
              onSelect = { onCommand(Command.SelectTab(tab.id)) },
              onClose = { onCommand(Command.CloseTab(tab.id)) },
            )
          }
        }
      }
      val plus = foreground.copy(alpha = 0.8f)
      Box {
        Canvas(
          Modifier
            .width(NEW_TAB_WIDTH)
            .height(TAB_HEIGHT)
            .titleBarClientRegion("tab-new")
            .pointerInput(Unit) { detectTapGestures { onCommand(Command.OpenNewTabMenu) } },
        ) {
          val center = Offset(size.width / 2, middle.toPx())
          val arm = PLUS_ARM.toPx()
          val stroke = 1.5.dp.toPx()
          drawLine(plus, center - Offset(arm, 0f), center + Offset(arm, 0f), stroke, StrokeCap.Round)
          drawLine(plus, center - Offset(0f, arm), center + Offset(0f, arm), stroke, StrokeCap.Round)
        }
        if (state.showingNewTabMenu) {
          val below = with(LocalDensity.current) { TAB_HEIGHT.roundToPx() }
          NewTabMenu(theme, state.orchestratorSummary ?: orchestratorSummary(null), IntOffset(0, below), onCommand)
        }
      }
      }
      if (buttons.isNotEmpty()) HeaderButtons(buttons, theme, text, TAB_HEIGHT, onCommand, onButtonBounds)
    }
  }
}

@Composable
private fun TabItem(
  key: String,
  label: TabLabel,
  active: Boolean,
  separated: Boolean,
  background: Color,
  text: TextStyle,
  middle: Dp,
  onDark: Boolean,
  onSelect: () -> Unit,
  onClose: () -> Unit,
) {
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val nameColor = if (active) text.color else text.color.copy(alpha = 0.6f)
  val separator = text.color.copy(alpha = 0.12f)
  ContextMenuArea(items = { listOf(ContextMenuItem("Close Tab", onClose)) }) {
    Row(
      Modifier
        .widthIn(TAB_MIN_WIDTH, TAB_MAX_WIDTH)
        .height(TAB_HEIGHT)
        .titleBarClientRegion(key)
        .drawBehind {
          if (separated) {
            val half = size.height / 4
            val width = 1.dp.toPx()
            drawLine(separator, Offset(width / 2, middle.toPx() - half), Offset(width / 2, middle.toPx() + half), width)
          }
        }
        .background(if (active) background else Color.Transparent, TAB_SHAPE)
        .hoverable(hover)
        .pointerInput(onSelect) { detectTapGestures { onSelect() } }
        .padding(horizontal = Spacing.m),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TabIcon(label, nameColor.copy(alpha = nameColor.alpha * 0.7f), middle, onDark, Modifier.padding(end = Spacing.s))
      BasicText(
        label.name,
        style = text.copy(color = nameColor),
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

@Composable
private fun TabIcon(label: TabLabel, color: Color, middle: Dp, onDark: Boolean, modifier: Modifier) {
  Box(modifier.size(ICON_SIZE, TAB_HEIGHT)) {
    when (label) {
      is TabLabel.Agent -> AgentLogo(label.app, onDark, Modifier.offset(y = middle - ICON_SIZE / 2))
      is TabLabel.Program -> Canvas(Modifier.fillMaxSize()) {
        val arm = PROMPT_ARM.toPx()
        val tip = Offset(size.width / 2 + arm / 2, middle.toPx())
        val stroke = 1.5.dp.toPx()
        drawLine(color, tip - Offset(arm, arm), tip, stroke, StrokeCap.Round)
        drawLine(color, tip - Offset(arm, -arm), tip, stroke, StrokeCap.Round)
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
