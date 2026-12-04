package io.github.mataku.nikol.ui

import io.github.mataku.nikol.ui.mac.SpinnerRing
import io.github.mataku.nikol.mod.ColumnAlign
import io.github.mataku.nikol.mod.ScrollOrientation
import io.github.mataku.nikol.ui.mac.ChoicePicker
import io.github.mataku.nikol.ui.mac.MacCheckbox
import io.github.mataku.nikol.ui.mac.MacSegmentedControl
import io.github.mataku.nikol.ui.mac.MacSlider
import io.github.mataku.nikol.ui.mac.openLink
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextDecoration
import io.github.mataku.nikol.ui.mac.rememberSpinSteps
import io.github.mataku.nikol.ui.mac.MacTooltip
import io.github.mataku.nikol.ui.mac.macTap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import io.github.mataku.nikol.mod.fillsPanel
import org.jetbrains.compose.resources.decodeToSvgPainter
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.foundation.Image
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import io.github.mataku.nikol.mod.agentAge
import io.github.mataku.nikol.mod.untilAgeChanges
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.rememberTextMeasurer
import io.github.mataku.nikol.mod.ModNode
import io.github.mataku.nikol.mod.PANEL_PADDING_X
import io.github.mataku.nikol.mod.hasSpinner
import io.github.mataku.nikol.mod.ModPanel
import io.github.mataku.nikol.mod.RowAlign
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.ui.mac.LocalMacColors
import io.github.mataku.nikol.ui.mac.MacColors
import io.github.mataku.nikol.ui.mac.MacSwitch
import io.github.mataku.nikol.ui.mac.MacDisclosureChevron
import androidx.compose.ui.focus.focusProperties
import kotlin.math.floor

private val ITEM_STEP = Spacing.l
private val ITEM_CENTER = ITEM_STEP / 2

private val RAIL_STEP = 20.dp
// The centre of a parent item's 10dp dot, which starts its row.
private val RAIL_CENTER = 5.dp

@Composable
fun ModPanelView(panel: ModPanel, theme: Theme, onClick: (String) -> Unit, modifier: Modifier = Modifier, topInset: Dp = 0.dp, onClose: (() -> Unit)? = null) {
  SharedSpinSteps(panel.tree) { PanelView(panel, theme, onClick, modifier, topInset, onClose) }
}

@Composable
private fun PanelView(panel: ModPanel, theme: Theme, onClick: (String) -> Unit, modifier: Modifier, topInset: Dp, onClose: (() -> Unit)?) {
  // Remembered: a new instance each time would keep every part of the tree from skipping when only one part changed.
  val colors = remember(theme) { ModColors(theme) }
  val type = LocalInterfaceText.current
  val body = type.style(type.type.body, colors.of("fg"))
  val heading = type.style(type.type.small, colors.of("fg").copy(alpha = 0.7f), FontWeight.SemiBold)
  Column(modifier.background(Color(opaque(theme.chrome)))) {
    val root = panel.tree
    val content = if (root is ModNode.Panel) root.body else root
    val bodyPadding = if (root is ModNode.Panel) root.sides(PANEL_PADDING_X) else Sides(Spacing.l.value.toInt(), Spacing.l.value.toInt())
    HeaderRow(
      if (root is ModNode.Panel) root.header else emptyList(),
      colors,
      body,
      onClick,
      Modifier.fillMaxWidth().height(if (topInset > 0.dp) topInset else Spacing.grid(7)).padding(horizontal = Spacing.l),
      inTitleBar = topInset > 0.dp,
      close = onClose?.let { close -> { CloseCross(colors.of("dim"), close, clientRegion(topInset > 0.dp, "mod-header-close").testTag("mod-close")) } },
    ) { BasicText(panel.name, style = heading, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = it) }
    Column(Modifier.weight(1f).fillMaxWidth().padding(start = bodyPadding.left.dp, end = bodyPadding.right.dp, top = Spacing.s, bottom = Spacing.s)) {
      // A terminal takes the height left, which it can only do when the tree above it is as tall as the panel.
      content?.let { NodeView(it, colors, body, onClick, if (fillsPanel(it)) Modifier.fillMaxSize() else stacked(it)) }
    }
    panel.error?.let { ModErrorLine(it, colors, body) }
  }
}

/** A mod's error under what it drew, so that what it drew stays usable. */
@Composable
fun ModErrorLine(error: String, colors: ModColors, body: TextStyle) {
  BasicText(
    error,
    style = body.copy(color = colors.of("status.blocked"), fontSize = LocalInterfaceText.current.type.note.sp),
    maxLines = 8,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier.fillMaxWidth().background(colors.of("fg").copy(alpha = 0.06f)).padding(horizontal = Spacing.l, vertical = Spacing.s),
  )
}

/** Mods name colors instead of giving values, so that a theme change reaches them and they cannot pick unreadable pairs. */
class ModColors(private val theme: Theme) {
  val background: Color get() = Color(opaque(theme.chrome))

  val mac: MacColors by lazy { MacColors.from(theme) }

  fun of(name: String?): Color = when (name) {
    "dim" -> Color(opaque(theme.foreground)).copy(alpha = 0.55f)
    "status.pending" -> Color(opaque(theme.agentMarks.idle))
    "status.inProgress" -> Color(opaque(theme.agentMarks.working))
    "status.blocked" -> Color(opaque(theme.agentMarks.blocked))
    "status.done" -> Color(opaque(theme.agentMarks.unread))
    "status.error" -> Color(opaque(theme.agentMarks.error))
    else -> Color(opaque(theme.foreground))
  }
}

@Composable
fun NodeView(node: ModNode, colors: ModColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier = Modifier) {
  when (node) {
    is ModNode.Column -> ColumnView(node, colors, body, onClick, modifier)
    is ModNode.Row -> RowView(node, colors, body, onClick, modifier)
    is ModNode.Text -> TextView(node, colors, body, modifier)
    is ModNode.Dot -> DotView(node, colors, body, modifier)
    is ModNode.Progress -> ProgressView(node, colors, modifier)
    is ModNode.Rail -> RailView(node, colors, body, modifier)
    is ModNode.Item -> ItemView(node, colors, body, modifier)
    is ModNode.Scroll -> ScrollView(node, colors, body, onClick, modifier)
    is ModNode.Button -> ButtonView(node, colors, body, onClick, modifier)
    is ModNode.Spacer -> Spacer(modifier.size(node.size.dp))
    is ModNode.Fill -> Spacer(modifier)
    is ModNode.Icon -> IconView(node, colors, modifier)
    is ModNode.Spinner -> SpinnerView(node, colors, modifier)
    is ModNode.AgentIcon -> LocalModAgentIcon.current(node.app, modifier)
    is ModNode.Age -> AgeView(node, colors, body, modifier)
    is ModNode.Divider -> Box(modifier.fillMaxWidth().height(1.dp).background(colors.of("fg").copy(alpha = 0.12f)))
    is ModNode.Terminal -> LocalModTerminal.current(node.id, modifier)
    is ModNode.WebView -> LocalModWebView.current(node, modifier)
    is ModNode.Markdown -> if (LocalModShowsMarkdown.current) {
      val look = remember(body, colors) { MarkdownLook(body, colors.of("fg"), colors.of("dim"), colors.mac.accent) }
      MarkdownView(node, look, modifier)
    }
    is ModNode.Switch -> SwitchView(node, colors, onClick, modifier)
    is ModNode.Disclosure -> DisclosureView(node, colors, body, onClick, modifier)
    is ModNode.TextField -> LocalModTextField.current?.let { host -> key(node.id) { TextFieldView(node, host, body, colors.of("dim"), modifier) } }
    is ModNode.Tabs -> TabsView(node, colors, body, modifier)
    is ModNode.Select -> SelectView(node, colors, modifier)
    is ModNode.Checkbox -> CheckboxView(node, colors, body, onClick, modifier)
    is ModNode.Badge -> BadgeView(node, colors, body, modifier)
    is ModNode.Card -> CardView(node, colors, body, onClick, modifier)
    is ModNode.CircularProgress -> CircularProgressView(node, colors, modifier)
    is ModNode.Slider -> SliderView(node, colors, modifier)
    is ModNode.Link -> LinkView(node, colors, body, modifier)
    // Only a popup or the footer draws a panel here, since they have no title row: its header goes on a row above its body.
    is ModNode.Panel -> Column(modifier) {
      val sides = node.sides(0)
      val inset = Modifier.padding(start = sides.left.dp, end = sides.right.dp)
      HeaderRow(node.header, colors, body, onClick, Modifier.fillMaxWidth().then(inset))
      node.body?.let { NodeView(it, colors, body, onClick, stacked(it).then(inset)) }
    }
  }
}

// In the window's title bar a part needs a client region, or a click on it would move the window instead of reaching the mod.
private fun clientRegion(inTitleBar: Boolean, key: String): Modifier = if (inTitleBar) Modifier.titleBarClientRegion(key) else Modifier

/**
 * The parts after the first [ModNode.Fill], or all of them without one, sit at the right end and are measured first, so that a long [title]
 * shortens rather than pushing a switch or a button out of the row; the title and the parts before the fill share the width left.
 */
@Composable
private fun HeaderRow(
  parts: List<ModNode>,
  colors: ModColors,
  body: TextStyle,
  onClick: (String) -> Unit,
  modifier: Modifier,
  inTitleBar: Boolean = false,
  close: (@Composable () -> Unit)? = null,
  title: (@Composable (Modifier) -> Unit)? = null,
) {
  val fill = parts.indexOfFirst { it is ModNode.Fill }
  val start = if (fill < 0) emptyList() else parts.subList(0, fill)
  val end = if (fill < 0) parts else parts.subList(fill + 1, parts.size).filter { it !is ModNode.Fill }
  Row(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
      title?.invoke(Modifier.weight(1f, fill = false))
      start.forEachIndexed { i, part -> NodeView(part, colors, body, onClick, clientRegion(inTitleBar, "mod-header-start-$i")) }
    }
    end.forEachIndexed { i, part -> NodeView(part, colors, body, onClick, clientRegion(inTitleBar, "mod-header-end-$i")) }
    close?.invoke()
  }
}

// Not focusable: a click would otherwise take the focus from the terminal, and the next keys would toggle the switch instead of reaching the shell.
@Composable
private fun SwitchView(node: ModNode.Switch, colors: ModColors, onClick: (String) -> Unit, modifier: Modifier) {
  CompositionLocalProvider(LocalMacColors provides colors.mac) {
    MacSwitch(node.on, { onClick(node.id) }, modifier.focusProperties { canFocus = false })
  }
}

@Composable
private fun DisclosureView(node: ModNode.Disclosure, colors: ModColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val fill = colors.of("fg").copy(alpha = if (hovered) 0.06f else 0f)
  Row(
    modifier.background(fill, Corners.controlShape).hoverable(hover).macTap { onClick(node.id) },
    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.width(Spacing.m), contentAlignment = Alignment.Center) {
      MacDisclosureChevron(node.open, colors.of("fg").copy(alpha = 0.7f))
    }
    Column(if (LocalSideways.current) Modifier else Modifier.weight(1f)) {
      node.children.forEach { NodeView(it, colors, body, onClick, stacked(it)) }
    }
  }
}

@Composable
private fun ColumnView(node: ModNode.Column, colors: ModColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
  Column(
    // Only as wide as what it holds otherwise, and then there is no room to move a child to the centre or the end.
    (if (node.align == ColumnAlign.START) modifier else modifier.fillMaxWidth()).padding(node.sides()),
    verticalArrangement = Arrangement.spacedBy(node.gap.dp),
    horizontalAlignment = when (node.align) {
      ColumnAlign.START -> Alignment.Start
      ColumnAlign.CENTER -> Alignment.CenterHorizontally
      ColumnAlign.END -> Alignment.End
    },
  ) {
    // A list shrinks to the height left, so that what comes after it stays inside a panel or popup of bounded height.
    node.children.forEachIndexed { index, it ->
      val child = when (it) {
        // A horizontal list is as tall as what it holds, so it has no height to give up.
        is ModNode.Scroll -> when {
          it.grow > 0 -> Modifier.weight(it.grow.toFloat())
          it.orientation == ScrollOrientation.HORIZONTAL -> Modifier
          else -> Modifier.weight(1f, fill = false)
        }
        is ModNode.Column -> if (it.grow > 0) Modifier.weight(it.grow.toFloat()) else Modifier
        is ModNode.Terminal, is ModNode.WebView, is ModNode.Markdown -> Modifier.weight(1f).fillMaxWidth()
        else -> stacked(it)
      }
      // A web view follows its id, so that a line shown or dropped above it does not close the page and load it again.
      key(if (it is ModNode.WebView) "webview:${it.id}" else index) { NodeView(it, colors, body, onClick, child) }
    }
  }
}

@Composable
private fun RowView(node: ModNode.Row, colors: ModColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
  Row(
    (if (node.height > 0) modifier.height(node.height.dp) else modifier.height(IntrinsicSize.Min))
      .padding(node.sides()),
    horizontalArrangement = Arrangement.spacedBy(node.gap.dp),
    verticalAlignment = when {
      node.align == RowAlign.BOTTOM -> Alignment.Bottom
      node.height > 0 || node.align == RowAlign.CENTER -> Alignment.CenterVertically
      else -> Alignment.Top
    },
  ) {
    val sideways = LocalSideways.current
    node.children.forEach { child ->
      val width = when {
        sideways -> Modifier
        child is ModNode.Scroll && child.grow > 0 -> Modifier.weight(child.grow.toFloat())
        // A list wider than the row scrolls within the width left rather than pushing what follows it out.
        child is ModNode.Scroll && child.orientation == ScrollOrientation.HORIZONTAL -> Modifier.weight(1f, fill = false)
        child is ModNode.Column || child is ModNode.Fill || child is ModNode.Slider || (child is ModNode.Text && child.width == 0 && child.grow) -> Modifier.weight(1f)
        else -> Modifier
      }
      // Only as wide as its size: as a square, an indent would make the row as tall as the indent is wide.
      if (child is ModNode.Spacer) Spacer(Modifier.width(child.size.dp)) else NodeView(child, colors, body, onClick, width)
    }
  }
}

@Composable
private fun TextView(node: ModNode.Text, colors: ModColors, body: TextStyle, modifier: Modifier) {
  BasicText(
    node.text,
    style = when (node.style) {
      io.github.mataku.nikol.mod.TextStyle.HEADING -> body.copy(fontSize = LocalInterfaceText.current.type.large.sp, fontWeight = FontWeight.SemiBold)
      io.github.mataku.nikol.mod.TextStyle.DIM -> body.copy(color = colors.of("dim"), fontSize = LocalInterfaceText.current.type.small.sp)
      io.github.mataku.nikol.mod.TextStyle.LABEL ->
        body.copy(color = colors.of("fg").copy(alpha = 0.7f), fontSize = LocalInterfaceText.current.type.small.sp, fontWeight = FontWeight.SemiBold)
      io.github.mataku.nikol.mod.TextStyle.NOTE -> body.copy(fontSize = LocalInterfaceText.current.type.note.sp)
      io.github.mataku.nikol.mod.TextStyle.BODY -> body
    }.let { style -> node.color?.let { style.copy(color = colors.of(it)) } ?: style }
      .let { style -> if (node.opacity < 1.0) style.copy(color = style.color.copy(alpha = style.color.alpha * node.opacity.toFloat())) else style }
      .let { style -> if (node.bold) style.copy(fontWeight = FontWeight.SemiBold) else style }
      .let { style -> if (node.align == io.github.mataku.nikol.mod.TextAlign.END) style.copy(textAlign = TextAlign.End) else style }
      .withLineHeight(node.lineHeight),
    maxLines = lineLimit(node.maxLines),
    overflow = TextOverflow.Ellipsis,
    modifier = if (node.width > 0) modifier.width(node.width.dp) else modifier,
  )
}

@Composable
private fun DotView(node: ModNode.Dot, colors: ModColors, body: TextStyle, modifier: Modifier) {
  Box(modifier.height(firstLineHeight(body)).width(node.size.dp), contentAlignment = Alignment.Center) {
    val color = colors.of(node.color)
    Canvas(Modifier.size(node.size.dp)) {
      if (node.filled) drawCircle(color) else drawCircle(color, radius = size.minDimension / 2 - 0.75.dp.toPx(), style = Stroke(1.5.dp.toPx()))
    }
  }
}

@Composable
private fun ScrollView(node: ModNode.Scroll, colors: ModColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
  CompositionLocalProvider(LocalReveal provides node.reveal) {
    if (node.orientation == ScrollOrientation.HORIZONTAL) {
      Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(node.gap.dp)) {
        CompositionLocalProvider(LocalSideways provides true) {
          node.children.forEach { NodeView(it, colors, body, onClick) }
        }
      }
    } else {
      Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(node.gap.dp)) {
        node.children.forEach { NodeView(it, colors, body, onClick, stacked(it)) }
      }
    }
  }
}

// A button in a list is as wide as the list, so that the whole row takes the click; in a row it is as wide as what it holds.
fun stacked(node: ModNode): Modifier =
  if (node is ModNode.Button || node is ModNode.Disclosure || node is ModNode.Checkbox || node is ModNode.Card || node is ModNode.Slider) Modifier.fillMaxWidth() else Modifier

private val LocalReveal = compositionLocalOf<String?> { null }

// Inside a horizontal list the width has no end, and a part weighted to share the width left would get none and not draw.
private val LocalSideways = compositionLocalOf { false }

/** Draws a mod's terminal by its id; the place that shows the mod provides it, since only it knows which mod's terminals to look up. */
val LocalModTerminal = compositionLocalOf<@Composable (id: String, modifier: Modifier) -> Unit> { { _, _ -> } }

/** Whether a mod's Markdown view is drawn; only the right panel and side mods set it, since a popup or the footer has no height left for it to take. */
val LocalModShowsMarkdown = compositionLocalOf { false }

/** Draws the icon of a coding agent by its app; the window provides it, since the icons the user put in nikol's folder are read there. */
val LocalModAgentIcon = compositionLocalOf<@Composable (app: String, modifier: Modifier) -> Unit> { { _, _ -> } }

class ModInput(val select: (id: String, item: String) -> Unit, val change: (id: String, value: Int) -> Unit)

val LocalModInput = compositionLocalOf<ModInput?> { null }

val LocalModOpenLink = staticCompositionLocalOf<(String) -> Unit> { { url -> openLink(url) } }

/** Sends a button's menu item to the mod; without it, as in a popup or the footer, a button opens no menu. */
val LocalModMenu = compositionLocalOf<((button: String, item: String) -> Unit)?> { null }

/** Where a text field's text goes and whether it has the keyboard; only the sidebar and a popup provide it, so that no other mod's field takes the keyboard from the terminal. */
/** The steps every spinner of a tree turns by, so that several working agents step on one timer and redraw the window once a step. */
val LocalModSpinSteps = compositionLocalOf<IntState?> { null }

/** Gives [content] one step count for the spinners of [tree], counting only while it holds one, unless one is given already. */
@Composable
fun SharedSpinSteps(tree: ModNode?, content: @Composable () -> Unit) {
  if (LocalModSpinSteps.current != null) return content()
  val spins = remember(tree) { tree != null && hasSpinner(tree) }
  CompositionLocalProvider(LocalModSpinSteps provides rememberSpinSteps(running = spins), content = content)
}

class ModTextFieldHost(
  /** Gets whether the user ended the field, with Return or by leaving it, rather than the field going with its tree. */
  val submit: (id: String, text: String, byUser: Boolean) -> Unit,
  val cancel: (id: String) -> Unit,
  val focused: (Boolean) -> Unit,
  /** Given by a popup: the field then sends its text here as it changes, never ends by itself, and leaves Return and Escape to the popup. */
  val change: ((id: String, text: String) -> Unit)? = null,
  /** Whether the IME composes in the field, for a popup that must leave every key to it meanwhile. */
  val composing: (Boolean) -> Unit = {},
)

val LocalModTextField = compositionLocalOf<ModTextFieldHost?> { null }

/** The wall clock an age counts from; tests replace it. */
val LocalModClock = staticCompositionLocalOf<() -> Long> { System::currentTimeMillis }

/** Draws a mod's web view; only the right panel and side mods provide it, so a popup or the footer leaves the place empty. */
val LocalModWebView = compositionLocalOf<@Composable (node: ModNode.WebView, modifier: Modifier) -> Unit> { { _, _ -> } }

@Composable
private fun ButtonView(node: ModNode.Button, colors: ModColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val reveal = remember { BringIntoViewRequester() }
  val revealed = LocalReveal.current == node.id
  LaunchedEffect(revealed) { if (revealed) reveal.bringIntoView() }
  val fill = colors.of("fg").copy(alpha = if (node.selected) 0.14f else if (hovered) 0.06f else 0f)
  val shape = remember(node.joinAbove, node.joinBelow) { joinedShape(node.joinAbove, node.joinBelow) }
  val onMenu = LocalModMenu.current
  val content: @Composable () -> Unit = {
    // A button inside another takes its own clicks: the inner tap detector consumes the press before the outer one sees it.
    Column(
      modifier
        .bringIntoViewRequester(reveal)
        .background(fill, shape)
        .hoverable(hover)
        .macTap { onClick(node.id) },
    ) {
      node.children.forEach { NodeView(it, colors, body, onClick, stacked(it)) }
    }
  }
  val withMenu: @Composable () -> Unit = if (onMenu == null || node.menu.isEmpty()) {
    content
  } else {
    { ContextMenuArea(items = { node.menu.map { item -> ContextMenuItem(item.label) { onMenu(node.id, item.id) } } }) { content() } }
  }
  MacTooltip(node.tooltip, body.copy(fontSize = LocalInterfaceText.current.type.note.sp), colors.background, colors.of("fg").copy(alpha = 0.18f)) { withMenu() }
}

private fun joinedShape(above: Boolean, below: Boolean): Shape {
  if (!above && !below) return Corners.controlShape
  val top = if (above) 0.dp else Corners.control
  val bottom = if (below) 0.dp else Corners.control
  return RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
}

// Each age waits on its own: the wait is a minute at most and only while it shows, and one timer for the whole tree would recompose every age at once.
@Composable
private fun AgeView(node: ModNode.Age, colors: ModColors, body: TextStyle, modifier: Modifier) {
  val clock = LocalModClock.current
  var now by remember(node.since) { mutableLongStateOf(clock()) }
  LaunchedEffect(node.since, clock) {
    while (true) {
      now = clock()
      delay(untilAgeChanges(listOf(node.since), now) ?: break)
    }
  }
  val age = agentAge(node.since, now)
  if (age.isEmpty()) return
  BasicText(
    age,
    style = body.copy(color = node.color?.let(colors::of) ?: colors.of("fg").copy(alpha = 0.5f), fontSize = LocalInterfaceText.current.type.note.sp),
    maxLines = 1,
    softWrap = false,
    modifier = modifier,
  )
}

@Composable
private fun IconView(node: ModNode.Icon, colors: ModColors, modifier: Modifier) {
  val color = colors.of(node.color).let { it.copy(alpha = it.alpha * node.opacity.toFloat()) }
  val svg = node.svg
  if (svg != null) {
    SvgIconView(svg, node.size, color, modifier)
    return
  }
  Canvas(modifier.size(node.size.dp)) {
    val w = size.width
    val h = size.height
    when (node.name) {
      "play" -> drawPath(
        Path().apply {
          moveTo(w * 0.22f, h * 0.12f)
          lineTo(w * 0.88f, h * 0.5f)
          lineTo(w * 0.22f, h * 0.88f)
          close()
        },
        color,
      )
      "stop" -> drawRoundRect(color, Offset(w * 0.18f, h * 0.18f), Size(w * 0.64f, h * 0.64f), CornerRadius(w * 0.08f))
      "branch" -> drawBranch(color)
      "plus" -> {
        val stroke = w * 0.045f
        drawLine(color, Offset(w * 0.32f, h * 0.5f), Offset(w * 0.68f, h * 0.5f), stroke)
        drawLine(color, Offset(w * 0.5f, h * 0.32f), Offset(w * 0.5f, h * 0.68f), stroke)
      }
      "reload" -> {
        val stroke = w * 0.12f
        val inset = stroke / 2 + w * 0.08f
        drawArc(color, -60f, 300f, false, Offset(inset, inset), Size(w - inset * 2, h - inset * 2), style = Stroke(stroke, cap = StrokeCap.Round))
        val tip = Offset(w * 0.5f + (w / 2 - inset) * 0.5f, h * 0.5f - (h / 2 - inset) * 0.866f)
        drawPath(
          Path().apply {
            moveTo(tip.x + w * 0.2f, tip.y - h * 0.08f)
            lineTo(tip.x + w * 0.06f, tip.y + h * 0.22f)
            lineTo(tip.x - w * 0.16f, tip.y - h * 0.02f)
            close()
          },
          color,
        )
      }
    }
  }
}

// Tinted rather than drawn in the file's own colours, so that a mod's icon follows the theme as the built-in ones do.
@Composable
private fun SvgIconView(svg: String, size: Int, color: Color, modifier: Modifier) {
  val density = LocalDensity.current
  val painter = remember(svg, density) { runCatching { svg.encodeToByteArray().decodeToSvgPainter(density) }.getOrNull() }
  if (painter == null) {
    Spacer(modifier.size(size.dp))
    return
  }
  Image(painter, contentDescription = null, modifier.size(size.dp), colorFilter = ColorFilter.tint(color))
}

@Composable
private fun SpinnerView(node: ModNode.Spinner, colors: ModColors, modifier: Modifier) {
  val track = node.track?.let { colors.of(it).copy(alpha = 0.5f) } ?: colors.of("dim").copy(alpha = 0.4f)
  SpinnerRing(LocalModSpinSteps.current ?: rememberSpinSteps(), colors.of(node.color ?: "status.inProgress"), track, strokeRatio = node.stroke.toFloat(), modifier.size(node.size.dp))
}

// Lines run the full height of a row, and rows sit with no gap between them, so the lines of a tree meet from row to row.
@Composable
private fun ItemView(node: ModNode.Item, colors: ModColors, body: TextStyle, modifier: Modifier) {
  val line = colors.of("dim").copy(alpha = 0.45f)
  val background = colors.background
  val dot = node.dot
  val dotColor = dot?.let { colors.of(it.color) }
  val depth = node.rails.size
  val firstLine = firstLineHeight(body)
  Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
    Canvas(Modifier.width(ITEM_STEP * (depth + 1)).fillMaxHeight()) {
      val step = ITEM_STEP.toPx()
      val stroke = 1.dp.toPx()
      val dotY = (node.padding.dp + firstLine / 2).toPx()
      fun x(column: Int) = column * step + ITEM_CENTER.toPx()
      node.rails.forEachIndexed { column, runs ->
        if (runs) drawLine(line, Offset(x(column), 0f), Offset(x(column), size.height), stroke)
      }
      if (node.branch && depth > 0) {
        drawLine(line, Offset(x(depth - 1), 0f), Offset(x(depth - 1), dotY), stroke)
        drawLine(line, Offset(x(depth - 1), dotY), Offset(x(depth), dotY), stroke)
      }
      if (node.up) drawLine(line, Offset(x(depth), 0f), Offset(x(depth), dotY), stroke)
      if (node.down) drawLine(line, Offset(x(depth), dotY), Offset(x(depth), size.height), stroke)
      if (dot != null && dotColor != null) {
        val radius = dot.size.dp.toPx() / 2
        val center = Offset(x(depth), dotY)
        // Painted over the lines with the panel's colour first, so that a hollow dot does not show a line through it.
        drawCircle(background, radius + stroke, center)
        if (dot.filled) drawCircle(dotColor, radius, center) else drawCircle(dotColor, radius - stroke / 2, center, style = Stroke(1.5.dp.toPx()))
      }
    }
    Column((if (LocalSideways.current) Modifier else Modifier.weight(1f)).padding(vertical = node.padding.dp), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
      BasicText(
        node.title,
        style = body.copy(color = colors.of(node.titleColor)).withLineHeight(node.lineHeight),
        maxLines = lineLimit(node.maxLines),
        overflow = TextOverflow.Ellipsis,
      )
      if (node.note.isNotEmpty()) {
        BasicText(
          node.note,
          style = body.copy(color = colors.of("dim"), fontSize = LocalInterfaceText.current.type.small.sp).withLineHeight(node.lineHeight),
          maxLines = lineLimit(node.noteMaxLines),
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun ProgressView(node: ModNode.Progress, colors: ModColors, modifier: Modifier) {
  val total = node.segments.sumOf { it.share }.takeIf { it > 0 } ?: 1.0
  val segmentColors = node.segments.map { colors.of(it.color) }
  Canvas(modifier.fillMaxWidth().height(4.dp)) {
    val gap = node.gap?.dp?.toPx() ?: 1f
    var start = 0.0
    node.segments.forEachIndexed { i, segment ->
      // Whole pixels at both ends: a fractional edge leaves an anti-aliased seam between thin segments.
      val left = floor(start / total * size.width).toFloat()
      start += segment.share
      val right = floor(start / total * size.width).toFloat()
      // Per segment rather than for the whole bar: a narrow segment beside wide ones would otherwise be all gap and lose its colour.
      val whole = right - left
      val width = if (i < node.segments.lastIndex && whole >= gap + 3f) whole - gap else whole
      if (width > 0) drawRect(segmentColors[i], Offset(left, 0f), Size(width, size.height))
    }
  }
}

@Composable
private fun RailView(node: ModNode.Rail, colors: ModColors, body: TextStyle, modifier: Modifier) {
  val line = colors.of("dim").copy(alpha = 0.35f)
  val firstLine = firstLineHeight(body)
  Canvas(modifier.width(RAIL_STEP * node.rails.size).fillMaxHeight()) {
    val step = RAIL_STEP.toPx()
    val center = RAIL_CENTER.toPx()
    val stroke = 1.dp.toPx()
    node.rails.forEachIndexed { depth, runs ->
      val x = depth * step + center
      if (runs) drawLine(line, Offset(x, 0f), Offset(x, size.height), stroke)
    }
    if (node.branch && node.rails.isNotEmpty()) {
      val x = (node.rails.size - 1) * step + center
      val y = (firstLine / 2).toPx()
      drawLine(line, Offset(x, 0f), Offset(x, y), stroke)
      drawLine(line, Offset(x, y), Offset(size.width, y), stroke)
    }
  }
}

// Trimmed: with the extra space kept above the first line, that line would sit below a dot beside it, which firstLineHeight places by the font's own line height.
private val CENTERED_LINES = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)

private fun TextStyle.withLineHeight(multiple: Double?): TextStyle =
  multiple?.let { copy(lineHeight = it.em, lineHeightStyle = CENTERED_LINES) } ?: this

private fun lineLimit(maxLines: Int): Int = if (maxLines > 0) maxLines else Int.MAX_VALUE

// Measured rather than fixed, so that a dot or a branch stays level with the first line of text at any interface font size.
@Composable
private fun firstLineHeight(style: TextStyle): Dp {
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  return remember(style, density) { with(density) { measurer.measure("H", style).size.height.toDp() } }
}

private data class Sides(val left: Int, val right: Int)

private fun ModNode.Panel.sides(default: Int) = (paddingX ?: default).let { Sides(paddingLeft ?: it, paddingRight ?: it) }

private fun ModNode.Column.sides() = paddingOf(padding, paddingX, paddingY, paddingLeft, paddingRight)

private fun ModNode.Row.sides() = paddingOf(padding, paddingX, paddingY, paddingLeft, paddingRight)

private fun paddingOf(padding: Int, x: Int?, y: Int?, left: Int?, right: Int?): PaddingValues {
  val sides = x ?: padding
  val ends = (y ?: padding).dp
  return PaddingValues(start = (left ?: sides).dp, top = ends, end = (right ?: sides).dp, bottom = ends)
}

@Composable
private fun TabsView(node: ModNode.Tabs, colors: ModColors, body: TextStyle, modifier: Modifier) {
  val input = LocalModInput.current
  CompositionLocalProvider(LocalMacColors provides colors.mac) {
    MacSegmentedControl(
      node.items.map { it.label },
      node.items.indexOfFirst { it.id == node.selected },
      { index -> input?.select(node.id, node.items[index].id) },
      body.copy(fontSize = LocalInterfaceText.current.type.small.sp),
      modifier,
    )
  }
}

// Not focusable, and its list leaves the keyboard where it was: beside a terminal, the next keys must still reach the shell.
@Composable
private fun SelectView(node: ModNode.Select, colors: ModColors, modifier: Modifier) {
  val input = LocalModInput.current
  val chosen = node.items.firstOrNull { it.id == node.selected }
  CompositionLocalProvider(LocalMacColors provides colors.mac) {
    ChoicePicker<ModNode.Choice?>(
      chosen,
      node.items,
      { it?.label.orEmpty() },
      "mod-select-${node.id}",
      { choice -> choice?.let { input?.select(node.id, it.id) } },
      modifier,
      enabled = input != null && node.items.isNotEmpty(),
      takesFocus = false,
    )
  }
}

// The whole row takes the click, label and all, as a checkbox's label does in macOS; it never takes the keyboard focus, as a switch does not.
@Composable
private fun CheckboxView(node: ModNode.Checkbox, colors: ModColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
  Row(modifier.macTap { onClick(node.id) }, horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
    CompositionLocalProvider(LocalMacColors provides colors.mac) { MacCheckbox(node.checked) }
    if (node.label.isNotEmpty()) BasicText(node.label, style = body, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun BadgeView(node: ModNode.Badge, colors: ModColors, body: TextStyle, modifier: Modifier) {
  val color = colors.of(node.color ?: "dim")
  val surface = if (node.filled) Modifier.background(color.copy(alpha = 0.18f), Corners.controlShape) else Modifier.border(1.dp, color.copy(alpha = 0.6f), Corners.controlShape)
  BasicText(
    node.text,
    style = body.copy(color = color, fontSize = LocalInterfaceText.current.type.note.sp),
    maxLines = 1,
    softWrap = false,
    modifier = modifier.then(surface).padding(horizontal = Spacing.s),
  )
}

@Composable
private fun CardView(node: ModNode.Card, colors: ModColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
  Column(
    modifier
      .clip(Corners.surfaceShape)
      .background(colors.of("fg").copy(alpha = 0.04f))
      .border(0.5.dp, colors.mac.border, Corners.surfaceShape)
      .padding(node.padding.dp),
    verticalArrangement = Arrangement.spacedBy(node.gap.dp),
  ) {
    node.children.forEach { NodeView(it, colors, body, onClick, stacked(it)) }
  }
}

@Composable
private fun CircularProgressView(node: ModNode.CircularProgress, colors: ModColors, modifier: Modifier) {
  val color = colors.of(node.color ?: "status.inProgress")
  val track = node.track?.let { colors.of(it).copy(alpha = 0.5f) } ?: colors.of("dim").copy(alpha = 0.4f)
  Canvas(modifier.size(node.size.dp)) {
    val stroke = size.minDimension * node.stroke.toFloat()
    val inset = stroke / 2
    val arc = Size(size.width - stroke, size.height - stroke)
    drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
    if (node.value > 0) drawArc(color, -90f, (node.value * 360).toFloat(), false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Butt))
  }
}

// While dragged, and after until the mod first gives a value other than the one it had at the release, the knob shows where it was dragged.
// The mod's answers to a drag arrive late, and following each would pull the knob back to a value the pointer already left.
@Composable
private fun SliderView(node: ModNode.Slider, colors: ModColors, modifier: Modifier) {
  val input = LocalModInput.current
  val modValue by rememberUpdatedState(node.value)
  var dragging by remember { mutableStateOf(false) }
  var dragged by remember(node.min, node.max, node.step) { mutableIntStateOf(node.value) }
  var valueAtRelease by remember(node.min, node.max, node.step) { mutableIntStateOf(node.value) }
  var holding by remember(node.min, node.max, node.step) { mutableStateOf(false) }
  LaunchedEffect(node.value) { if (node.value != valueAtRelease) holding = false }
  val shown = if (dragging || (holding && node.value == valueAtRelease)) dragged else node.value
  CompositionLocalProvider(LocalMacColors provides colors.mac) {
    MacSlider(
      (shown - node.min) / node.step,
      0..(node.max - node.min) / node.step,
      { index ->
        val value = node.min + index * node.step
        dragged = value
        input?.change(node.id, value)
      },
      modifier,
      takesFocus = false,
      onDrag = { down ->
        if (down) dragged = shown
        dragging = down
        if (!down) {
          valueAtRelease = modValue
          holding = true
        }
      },
    )
  }
}

@Composable
private fun LinkView(node: ModNode.Link, colors: ModColors, body: TextStyle, modifier: Modifier) {
  val url = node.url
  if (url == null) {
    BasicText(node.text, style = body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
    return
  }
  val open = LocalModOpenLink.current
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  BasicText(
    node.text,
    style = body.copy(color = colors.mac.accent, textDecoration = if (hovered) TextDecoration.Underline else null),
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = modifier.hoverable(hover).pointerHoverIcon(PointerIcon.Hand).macTap { open(url) },
  )
}
