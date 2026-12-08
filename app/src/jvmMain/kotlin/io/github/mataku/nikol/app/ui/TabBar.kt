package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.ui.core.Corners
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.ReorderState
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.macTap
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.onSizeChanged
import io.github.mataku.nikol.app.chrome.BarTab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.ui.core.opaque
import io.github.mataku.nikol.ui.core.rememberReorder
import io.github.mataku.nikol.ui.core.reorderGesture
import io.github.mataku.nikol.ui.core.reorderItem
import io.github.mataku.nikol.ui.core.titleBarClientRegion
import io.github.mataku.nikol.ui.core.view.ReorderSlot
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
import io.github.mataku.nikol.app.state.TabLabel
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import org.jetbrains.skia.Font
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.chrome.TabBarModel
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme

private val TAB_MIN_WIDTH = 80.dp
private val TAB_MAX_WIDTH = 200.dp
private val TAB_HEIGHT = TITLE_BAR_HEIGHT
private val TAB_SHAPE = RoundedCornerShape(topStart = Corners.surface, topEnd = Corners.surface)
private val NEW_TAB_WIDTH = Spacing.xxl
private val ICON_SIZE = AGENT_ICON_SIZE
private val CLOSE_SIZE = Spacing.m

/** The room on either side of a tab's content, which the pane header under it keeps on its left too. */
internal val TAB_PADDING = Spacing.m
private val CLOSE_ARM = 3.5.dp
private val PLUS_ARM = 5.dp

// Taps go through pointerInput rather than clickable: clickable is focusable and could keep the focus away from the terminal.
@Composable
fun TabBar(
  model: TabBarModel?,
  theme: Theme,
  onCommand: (Command) -> Unit,
  modifier: Modifier = Modifier,
  header: HeaderBar? = null,
  onHeaderClick: (String) -> Unit = {},
  onButtonBounds: (String, Rect?) -> Unit = { _, _ -> },
) {
  val foreground = Color(opaque(theme.foreground))
  val type = LocalInterfaceText.current
  val text = type.style(type.type.small, foreground)
  val middle = capitalsMiddle(text)
  Box(modifier.background(Color(opaque(theme.chrome)))) {
    if (model == null) return@Box
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
      // Not a spacer between the tabs and the buttons: with two weights the tabs would be held to half of the width.
      Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
      val scroll = rememberScrollState()
      val order = model.tabs.map { it.key }
      val reorder = rememberReorder(order)
      // Kept across orders: a size reaches onSizeChanged only when it changes, not again for the state a new order brings.
      val widths = remember { HashMap<TabId, Float>() }
      val tabs by rememberUpdatedState(model.tabs)
      val command by rememberUpdatedState(onCommand)
      Row(Modifier.weight(1f, fill = false).reorderingTabs(reorder, scroll, widths, { tabs }, { command(it) }).horizontalScroll(scroll)) {
        model.tabs.forEach { tab ->
          key(tab.key.value) {
            TabItem(
              modifier = Modifier
                .onSizeChanged { widths[tab.key] = it.width.toFloat() }
                .reorderItem(reorder, tab.key, horizontal = true),
              key = "tab-${tab.key.value}",
              label = tab.label,
              active = tab.active,
              separated = tab.separated,
              background = Color(opaque(theme.background)),
              text = text,
              middle = middle,
              onSelect = { onCommand(Command.SelectTab(tab.id)) },
              onClose = { onCommand(Command.CloseTabGroup(tab.id)) },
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
            .macTap { onCommand(Command.OpenNewTabMenu) },
        ) {
          val center = Offset(size.width / 2, middle.toPx())
          val arm = PLUS_ARM.toPx()
          val stroke = 1.5.dp.toPx()
          drawLine(plus, center - Offset(arm, 0f), center + Offset(arm, 0f), stroke, StrokeCap.Round)
          drawLine(plus, center - Offset(0f, arm), center + Offset(0f, arm), stroke, StrokeCap.Round)
        }
        model.newTabMenu?.let { menu ->
          val below = with(LocalDensity.current) { TAB_HEIGHT.roundToPx() }
          NewTabMenu(theme, menu.orchestratorSummary, IntOffset(0, below), onCommand)
        }
      }
      }
      header?.let { HeaderButtons(it, theme, text, TAB_HEIGHT, onCommand, onHeaderClick, onButtonBounds) }
    }
  }
}

@Composable
private fun TabItem(
  modifier: Modifier,
  key: String,
  label: TabLabel,
  active: Boolean,
  separated: Boolean,
  background: Color,
  text: TextStyle,
  middle: Dp,
  onSelect: () -> Unit,
  onClose: () -> Unit,
) {
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val nameColor = if (active) text.color else text.color.copy(alpha = 0.6f)
  val separator = text.color.copy(alpha = 0.12f)
  ContextMenuArea(items = { listOf(ContextMenuItem("Close", onClose)) }) {
    Row(
      modifier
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
        .macTap { onSelect() }
        .padding(horizontal = TAB_PADDING),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TabIcon(label, nameColor.copy(alpha = nameColor.alpha * 0.7f), middle, Modifier.padding(end = Spacing.s).testTag("$key-icon"))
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
          .then(if (shown) Modifier.macTap { onClose() } else Modifier),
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

// The tabs sit side by side with no gap, so each starts where the one before it ends, here on screen, which the scroll shifts.
// No scroll is handed to the gesture: the tab bar scrolls only when the tabs do not fit, and does not scroll by itself at its ends during a drag.
private fun Modifier.reorderingTabs(
  reorder: ReorderState<TabId>,
  scroll: ScrollState,
  widths: MutableMap<TabId, Float>,
  tabs: () -> List<BarTab>,
  onCommand: (Command) -> Unit,
): Modifier {
  fun idOf(key: TabId): TabId? = tabs().firstOrNull { it.key == key }?.id
  return reorderGesture(
    reorder,
    horizontal = true,
    scroll = null,
    slotsAt = {
      val order = tabs().map { it.key }
      widths.keys.retainAll(order.toSet())
      var start = -scroll.value.toFloat()
      order.map { key -> ReorderSlot(key, start, widths[key] ?: 0f).also { start += it.size } }
    },
    onStart = { key -> idOf(key)?.let { onCommand(Command.SelectTab(it)) } },
    onMove = { move -> idOf(move.key)?.let { onCommand(Command.MoveTab(it, move.before?.let(::idOf))) } },
  )
}

@Composable
private fun TabIcon(label: TabLabel, color: Color, middle: Dp, modifier: Modifier) {
  Box(modifier.size(ICON_SIZE, TAB_HEIGHT)) {
    when (label) {
      is TabLabel.Agent -> AgentIconView(label.app, Modifier.offset(y = middle - ICON_SIZE / 2))
      is TabLabel.Program -> Canvas(Modifier.fillMaxSize()) { drawPrompt(color, Offset(size.width / 2, middle.toPx())) }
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
