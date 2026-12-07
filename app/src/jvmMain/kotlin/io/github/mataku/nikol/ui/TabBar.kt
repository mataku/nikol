package io.github.mataku.nikol.ui

import io.github.mataku.nikol.ui.mac.macTap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.layout.onSizeChanged
import io.github.mataku.nikol.chrome.BarTab
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.view.ReorderDrag
import io.github.mataku.nikol.view.ReorderMove
import io.github.mataku.nikol.view.ReorderSlot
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
import io.github.mataku.nikol.chrome.TabBarModel
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.Theme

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
private val REORDER_SLOP = 4.dp
private const val GIVE_WAY_MILLIS = 150

// Taps go through pointerInput rather than clickable: clickable is focusable and could keep the focus away from the terminal.
@Composable
fun TabBar(
  model: TabBarModel?,
  theme: Theme,
  onCommand: (Command) -> Unit,
  modifier: Modifier = Modifier,
  buttons: List<HeaderButton> = emptyList(),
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
      val slop = with(LocalDensity.current) { REORDER_SLOP.toPx() }
      val reorder = remember(order, slop) { TabReorder(slop, order) }
      val tabs by rememberUpdatedState(model.tabs)
      val command by rememberUpdatedState(onCommand)
      Row(Modifier.weight(1f, fill = false).reorderingTabs(reorder, scroll, { tabs }, { command(it) }).horizontalScroll(scroll)) {
        model.tabs.forEach { tab ->
          key(tab.key.value) {
            val shift = givingWay(reorder, tab.key)
            val follows = reorder.following == tab.key
            TabItem(
              modifier = Modifier
                .zIndex(if (follows) 1f else 0f)
                .onSizeChanged { reorder.widths[tab.key] = it.width.toFloat() }
                .graphicsLayer { translationX = if (reorder.following == tab.key) reorder.pointerShift else shift.value },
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
      if (buttons.isNotEmpty()) HeaderButtons(buttons, theme, text, TAB_HEIGHT, onCommand, onButtonBounds)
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

/**
 * A drag along the tab bar, as state the tab bar draws from: the tab following the pointer, and where the others give way to.
 * Made anew whenever the tabs or their order change, which ends a drag that a closed tab or another workspace on screen left behind.
 */
private class TabReorder(slop: Float, private val order: List<TabId>) {
  private val drag = ReorderDrag<TabId>(slop)
  val widths = HashMap<TabId, Float>()
  var following by mutableStateOf<TabId?>(null)
    private set
  var pointerShift by mutableFloatStateOf(0f)
    private set
  var shifts by mutableStateOf<Map<TabId, Float>>(emptyMap())
    private set
  var released: TabId? = null
    private set

  fun press(at: Float): Boolean {
    released = null
    var start = 0f
    return drag.press(order.map { key -> ReorderSlot(key, start, widths[key] ?: 0f).also { start += it.size } }, at)
  }

  /** The tab that starts following the pointer with this move, if one does. */
  fun moveTo(at: Float): TabId? {
    val started = !drag.dragging
    val target = drag.target
    if (!drag.moveTo(at)) return null
    val key = drag.dragged ?: return null
    following = key
    pointerShift = drag.shiftOf(key)
    if (started || drag.target != target) shifts = drag.shifts() - key
    return key.takeIf { started }
  }

  fun release(): ReorderMove<TabId>? {
    val key = following ?: return drag.release()
    val move = drag.release()
    released = key
    shifts = drag.shifts()
    following = null
    return move
  }

  fun cancel() {
    drag.cancel()
    shifts = emptyMap()
    following = null
  }
}

// One pointer handler for the whole row rather than one per tab: a tab moved with graphicsLayer carries its own pointer coordinates along, so the pointer would seem to stand still over it.
// Placed before horizontalScroll, so positions are the row's on screen and the scroll is added to reach the tabs' own.
private fun Modifier.reorderingTabs(reorder: TabReorder, scroll: ScrollState, tabs: () -> List<BarTab>, onCommand: (Command) -> Unit): Modifier =
  pointerInput(reorder) {
    fun idOf(key: TabId): TabId? = tabs().firstOrNull { it.key == key }?.id
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false)
      if (!currentEvent.buttons.isPrimaryPressed || !reorder.press(down.position.x + scroll.value)) return@awaitEachGesture
      try {
        while (true) {
          val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
          if (!change.pressed) {
            val dragged = reorder.following != null
            reorder.release()?.let { move -> idOf(move.key)?.let { onCommand(Command.MoveTab(it, move.before?.let(::idOf))) } }
            if (dragged) change.consume()
            return@awaitEachGesture
          }
          val started = reorder.moveTo(change.position.x + scroll.value)
          if (reorder.following != null) change.consume()
          started?.let(::idOf)?.let { onCommand(Command.SelectTab(it)) }
        }
      } finally {
        if (reorder.following != null) reorder.cancel()
      }
    }
  }

/** How far a tab that is not following the pointer is drawn from its place: it slides to where it gives way, and from where it was let go. */
@Composable
private fun givingWay(reorder: TabReorder, key: TabId): Animatable<Float, AnimationVector1D> {
  val shift = remember(reorder) { Animatable(0f) }
  val target = reorder.shifts[key] ?: 0f
  val follows = reorder.following == key
  LaunchedEffect(reorder, target, follows) {
    if (follows) return@LaunchedEffect
    if (reorder.released == key) shift.snapTo(reorder.pointerShift)
    // animateTo asks for frames for its whole duration even when the value is already there, and each frame draws the whole window again.
    if (shift.value != target) shift.animateTo(target, tween(GIVE_WAY_MILLIS))
  }
  return shift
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
