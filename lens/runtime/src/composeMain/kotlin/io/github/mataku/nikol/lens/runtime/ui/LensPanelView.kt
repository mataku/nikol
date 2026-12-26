package io.github.mataku.nikol.lens.runtime.ui

import io.github.mataku.nikol.ui.core.CloseCross
import io.github.mataku.nikol.ui.core.Corners
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.ReorderState
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.drawBranch
import io.github.mataku.nikol.ui.core.mac.SpinnerRing
import io.github.mataku.nikol.lens.runtime.ColumnAlign
import io.github.mataku.nikol.lens.runtime.ScrollOrientation
import io.github.mataku.nikol.ui.core.mac.ChoicePicker
import io.github.mataku.nikol.ui.core.mac.MacCheckbox
import io.github.mataku.nikol.ui.core.mac.MacSegmentedControl
import io.github.mataku.nikol.ui.core.mac.MacSlider
import io.github.mataku.nikol.ui.core.opaque
import io.github.mataku.nikol.ui.core.ReorderList
import io.github.mataku.nikol.ui.core.rememberReorder
import io.github.mataku.nikol.ui.core.reorderGesture
import io.github.mataku.nikol.ui.core.reorderItem
import io.github.mataku.nikol.ui.core.titleBarClientRegion
import kotlin.time.Clock
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.layout.onSizeChanged
import io.github.mataku.nikol.ui.core.view.ReorderSlot
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextDecoration
import io.github.mataku.nikol.ui.core.mac.rememberSpinSteps
import io.github.mataku.nikol.ui.core.mac.MacTooltip
import io.github.mataku.nikol.ui.core.mac.macTap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import io.github.mataku.nikol.lens.runtime.fillsPanel
import org.jetbrains.compose.resources.decodeToSvgPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Density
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import io.github.mataku.nikol.lens.runtime.agentAge
import io.github.mataku.nikol.lens.runtime.untilAgeChanges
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
import androidx.compose.ui.graphics.compositeOver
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
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.PANEL_PADDING_X
import io.github.mataku.nikol.lens.runtime.hasSpinner
import io.github.mataku.nikol.lens.runtime.LensPanel
import io.github.mataku.nikol.lens.runtime.RowAlign
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MacColors
import io.github.mataku.nikol.ui.core.mac.MacSwitch
import io.github.mataku.nikol.ui.core.mac.MacDisclosureChevron
import io.github.mataku.nikol.ui.core.mac.MacMenuChoice
import io.github.mataku.nikol.ui.core.mac.MacMenuPopup
import androidx.compose.ui.focus.focusProperties
import kotlin.math.floor

private val ITEM_STEP = Spacing.l
private val ITEM_CENTER = ITEM_STEP / 2

private val RAIL_STEP = 20.dp
// The centre of a parent item's 10dp dot, which starts its row.
private val RAIL_CENTER = 5.dp

@Composable
fun LensPanelView(panel: LensPanel, theme: Theme, onClick: (String) -> Unit, modifier: Modifier = Modifier, topInset: Dp = 0.dp, onClose: (() -> Unit)? = null) {
  SharedSpinSteps(panel.tree) { PanelView(panel, theme, onClick, modifier, topInset, onClose) }
}

@Composable
private fun PanelView(panel: LensPanel, theme: Theme, onClick: (String) -> Unit, modifier: Modifier, topInset: Dp, onClose: (() -> Unit)?) {
  // Remembered: a new instance each time would keep every part of the tree from skipping when only one part changed.
  val colors = remember(theme) { LensColors(theme) }
  val type = LocalInterfaceText.current
  val body = type.style(type.type.body, colors.of("fg"))
  val heading = type.style(type.type.small, colors.of("fg").copy(alpha = 0.7f), FontWeight.SemiBold)
  Column(modifier.background(Color(opaque(theme.chrome)))) {
    val root = panel.tree
    val content = if (root is LensNode.Panel) root.body else root
    val bodyPadding = if (root is LensNode.Panel) root.sides(PANEL_PADDING_X) else Sides(Spacing.l.value.toInt(), Spacing.l.value.toInt())
    HeaderRow(
      if (root is LensNode.Panel) root.header else emptyList(),
      colors,
      body,
      onClick,
      Modifier.fillMaxWidth().height(if (topInset > 0.dp) topInset else Spacing.grid(7)).padding(horizontal = Spacing.l),
      inTitleBar = topInset > 0.dp,
      close = onClose?.let { close -> { CloseCross(colors.of("dim"), close, clientRegion(topInset > 0.dp, "lens-header-close").testTag("lens-close")) } },
      title = if ((root as? LensNode.Panel)?.showTitle == false) null else { { BasicText(panel.name, style = heading, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = it) } },
    )
    Column(Modifier.weight(1f).fillMaxWidth().padding(start = bodyPadding.left.dp, end = bodyPadding.right.dp, top = Spacing.s, bottom = Spacing.s)) {
      // A terminal takes the height left, which it can only do when the tree above it is as tall as the panel.
      content?.let { NodeView(it, colors, body, onClick, if (fillsPanel(it)) Modifier.fillMaxSize() else stacked(it)) }
    }
    panel.error?.let { LensErrorLine(it, colors, body) }
  }
}

/** A lens's error under what it drew, so that what it drew stays usable. */
@Composable
fun LensErrorLine(error: String, colors: LensColors, body: TextStyle) {
  BasicText(
    error,
    style = body.copy(color = colors.of("status.blocked"), fontSize = LocalInterfaceText.current.type.note.sp),
    maxLines = 8,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier.fillMaxWidth().background(colors.of("fg").copy(alpha = 0.06f)).padding(horizontal = Spacing.l, vertical = Spacing.s),
  )
}

/** Lenses name colors instead of giving values, so that a theme change reaches them and they cannot pick unreadable pairs. */
class LensColors(private val theme: Theme) {
  val background: Color get() = Color(opaque(theme.chrome))

  val mac: MacColors by lazy { MacColors.from(theme) }

  /** The terminal's green and red, so that a diff reads as `git diff --color` does in the same theme. */
  val added: Color get() = Color(opaque(theme.ansi[2]))
  val removed: Color get() = Color(opaque(theme.ansi[1]))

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
fun NodeView(node: LensNode, colors: LensColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier = Modifier) {
  when (node) {
    is LensNode.Column -> ColumnView(node, colors, body, onClick, modifier)
    is LensNode.Row -> RowView(node, colors, body, onClick, modifier)
    is LensNode.Text -> TextView(node, colors, body, modifier)
    is LensNode.Dot -> DotView(node, colors, body, modifier)
    is LensNode.Progress -> ProgressView(node, colors, modifier)
    is LensNode.Rail -> RailView(node, colors, body, modifier)
    is LensNode.Item -> ItemView(node, colors, body, modifier)
    is LensNode.Scroll -> ScrollView(node, colors, body, onClick, modifier)
    is LensNode.Button -> ButtonView(node, colors, body, onClick, modifier)
    is LensNode.MenuButton -> key(node.id) { MenuButtonView(node, colors, body, onClick, modifier) }
    is LensNode.CloseButton -> MacTooltip(node.tooltip, body.copy(fontSize = LocalInterfaceText.current.type.note.sp), colors.background, colors.of("fg").copy(alpha = 0.18f)) {
      CloseCross(colors.of(node.color ?: "dim"), { onClick(node.id) }, modifier.testTag("lens-close-button-${node.id}"), node.size.dp)
    }
    is LensNode.Spacer -> Spacer(modifier.size(node.size.dp))
    is LensNode.Fill -> Spacer(modifier)
    is LensNode.Icon -> IconView(node, colors, modifier)
    is LensNode.Spinner -> SpinnerView(node, colors, modifier)
    is LensNode.AgentIcon -> LocalLensAgentIcon.current(node.app, modifier)
    is LensNode.Age -> AgeView(node, colors, body, modifier)
    is LensNode.Divider -> Box((if (node.vertical) modifier.fillMaxHeight().width(1.dp) else modifier.fillMaxWidth().height(1.dp)).background(colors.of("fg").copy(alpha = 0.12f)))
    is LensNode.HeaderButton -> LocalLensHeaderButton.current(node, modifier)
    is LensNode.Terminal -> LocalLensTerminal.current(node.id, modifier)
    is LensNode.WebView -> LocalLensWebView.current(node, modifier)
    is LensNode.Markdown -> if (LocalLensShowsDocuments.current) {
      val look = remember(body, colors) { MarkdownLook(body, colors.of("fg"), colors.of("dim"), colors.mac.accent) }
      MarkdownView(node, look, modifier)
    }
    is LensNode.Diff -> if (LocalLensShowsDocuments.current) {
      val look = remember(body, colors) { DiffLook(body, colors.of("fg"), colors.of("dim"), colors.added, colors.removed) }
      DiffView(node, look, modifier)
    }
    is LensNode.Switch -> SwitchView(node, colors, onClick, modifier)
    is LensNode.Disclosure -> DisclosureView(node, colors, body, onClick, modifier)
    is LensNode.TextField -> LocalLensTextField.current?.let { host -> key(node.id) { TextFieldView(node, host, body.withFontSize(node.fontSize), colors.of("dim"), modifier) } }
    is LensNode.Tabs -> TabsView(node, colors, body, modifier)
    is LensNode.Select -> SelectView(node, colors, modifier)
    is LensNode.Checkbox -> CheckboxView(node, colors, body, onClick, modifier)
    is LensNode.Badge -> BadgeView(node, colors, body, modifier)
    is LensNode.Card -> CardView(node, colors, body, onClick, modifier)
    is LensNode.CircularProgress -> CircularProgressView(node, colors, modifier)
    is LensNode.Slider -> SliderView(node, colors, modifier)
    is LensNode.Link -> LinkView(node, colors, body, modifier)
    // Only a popup or the footer draws a panel here, since they have no title row: its header goes on a row above its body.
    is LensNode.Panel -> Column(modifier) {
      val sides = node.sides(0)
      val inset = Modifier.padding(start = sides.left.dp, end = sides.right.dp)
      HeaderRow(node.header, colors, body, onClick, Modifier.fillMaxWidth().then(inset))
      node.body?.let { NodeView(it, colors, body, onClick, stacked(it).then(inset)) }
    }
  }
}

// In the window's title bar a part needs a client region, or a click on it would move the window instead of reaching the lens.
private fun clientRegion(inTitleBar: Boolean, key: String): Modifier = if (inTitleBar) Modifier.titleBarClientRegion(key) else Modifier

/**
 * The parts after the first [LensNode.Fill], or all of them without one, sit at the right end and are measured first, so that a long [title]
 * shortens rather than pushing a switch or a button out of the row; the title and the parts before the fill share the width left.
 */
@Composable
private fun HeaderRow(
  parts: List<LensNode>,
  colors: LensColors,
  body: TextStyle,
  onClick: (String) -> Unit,
  modifier: Modifier,
  inTitleBar: Boolean = false,
  close: (@Composable () -> Unit)? = null,
  title: (@Composable (Modifier) -> Unit)? = null,
) {
  val fill = parts.indexOfFirst { it is LensNode.Fill }
  val start = if (fill < 0) emptyList() else parts.subList(0, fill)
  val end = if (fill < 0) parts else parts.subList(fill + 1, parts.size).filter { it !is LensNode.Fill }
  Row(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
      title?.invoke(Modifier.weight(1f, fill = false))
      start.forEachIndexed { i, part -> NodeView(part, colors, body, onClick, clientRegion(inTitleBar, "lens-header-start-$i")) }
    }
    end.forEachIndexed { i, part -> NodeView(part, colors, body, onClick, clientRegion(inTitleBar, "lens-header-end-$i")) }
    close?.invoke()
  }
}

// Not focusable: a click would otherwise take the focus from the terminal, and the next keys would toggle the switch instead of reaching the shell.
@Composable
private fun SwitchView(node: LensNode.Switch, colors: LensColors, onClick: (String) -> Unit, modifier: Modifier) {
  CompositionLocalProvider(LocalMacColors provides colors.mac) {
    MacSwitch(node.on, { onClick(node.id) }, modifier.focusProperties { canFocus = false })
  }
}

@Composable
private fun DisclosureView(node: LensNode.Disclosure, colors: LensColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val fill = colors.of("fg").copy(alpha = if (hovered) 0.06f else 0f)
  Row(
    modifier.background(fill, Corners.controlShape).hoverable(hover).macTap { onClick(node.id) }.padding(node.padding.dp),
    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.width(Spacing.m), contentAlignment = Alignment.Center) {
      MacDisclosureChevron(node.open, colors.of("fg").copy(alpha = 0.7f))
    }
    Column(if (LocalSideways.current) Modifier else Modifier.weight(1f)) {
      Over(fill, colors) { node.children.forEach { NodeView(it, colors, body, onClick, stacked(it)) } }
    }
  }
}

@Composable
private fun ColumnView(node: LensNode.Column, colors: LensColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
  val reorder = rememberColumnReorder(node.children, node.gap, scroll = null, around = LocalList.current)
  Column(
    // Only as wide as what it holds otherwise, and then there is no room to move a child to the centre or the end.
    (if (node.align == ColumnAlign.START) modifier else modifier.fillMaxWidth()).padding(node.sides()).then(reorder?.gesture ?: Modifier),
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
        is LensNode.Scroll -> when {
          it.grow > 0 -> Modifier.weight(it.grow.toFloat())
          it.orientation == ScrollOrientation.HORIZONTAL -> Modifier
          else -> Modifier.weight(1f, fill = false)
        }
        is LensNode.Column -> if (it.grow > 0) Modifier.weight(it.grow.toFloat()) else Modifier
        is LensNode.Terminal, is LensNode.WebView, is LensNode.Markdown, is LensNode.Diff -> Modifier.weight(1f).fillMaxWidth()
        else -> stacked(it)
      }
      // A web view follows its id, so that a line shown or dropped above it does not close the page and load it again.
      key(if (it is LensNode.WebView) "webview:${it.id}" else index) { NodeView(it, colors, body, onClick, child.then(reorder?.item(index, it) ?: Modifier)) }
    }
  }
}

@Composable
private fun RowView(node: LensNode.Row, colors: LensColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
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
        child is LensNode.Scroll && child.grow > 0 -> Modifier.weight(child.grow.toFloat())
        // A list wider than the row scrolls within the width left rather than pushing what follows it out.
        child is LensNode.Scroll && child.orientation == ScrollOrientation.HORIZONTAL -> Modifier.weight(1f, fill = false)
        child is LensNode.Column || child is LensNode.Fill || child is LensNode.Slider || (child is LensNode.Text && child.width == 0 && child.grow) -> Modifier.weight(1f)
        else -> Modifier
      }
      // Only as wide as its size: as a square, an indent would make the row as tall as the indent is wide.
      if (child is LensNode.Spacer) Spacer(Modifier.width(child.size.dp)) else NodeView(child, colors, body, onClick, width)
    }
  }
}

@Composable
private fun TextView(node: LensNode.Text, colors: LensColors, body: TextStyle, modifier: Modifier) {
  BasicText(
    node.text,
    style = when (node.style) {
      io.github.mataku.nikol.lens.runtime.TextStyle.HEADING -> body.copy(fontSize = LocalInterfaceText.current.type.large.sp, fontWeight = FontWeight.SemiBold)
      io.github.mataku.nikol.lens.runtime.TextStyle.DIM -> body.copy(color = colors.of("dim"), fontSize = LocalInterfaceText.current.type.small.sp)
      io.github.mataku.nikol.lens.runtime.TextStyle.LABEL ->
        body.copy(color = colors.of("fg").copy(alpha = 0.7f), fontSize = LocalInterfaceText.current.type.small.sp, fontWeight = FontWeight.SemiBold)
      io.github.mataku.nikol.lens.runtime.TextStyle.NOTE -> body.copy(fontSize = LocalInterfaceText.current.type.note.sp)
      io.github.mataku.nikol.lens.runtime.TextStyle.BODY -> body
    }.let { style -> node.color?.let { style.copy(color = colors.of(it)) } ?: style }
      .let { style -> if (node.opacity < 1.0) style.copy(color = style.color.copy(alpha = style.color.alpha * node.opacity.toFloat())) else style }
      .withFontSize(node.fontSize)
      .let { style -> if (node.bold) style.copy(fontWeight = FontWeight.SemiBold) else style }
      .let { style -> if (node.align == io.github.mataku.nikol.lens.runtime.TextAlign.END) style.copy(textAlign = TextAlign.End) else style }
      .withLineHeight(node.lineHeight),
    maxLines = lineLimit(node.maxLines),
    overflow = TextOverflow.Ellipsis,
    modifier = if (node.width > 0) modifier.width(node.width.dp) else modifier,
  )
}

@Composable
private fun DotView(node: LensNode.Dot, colors: LensColors, body: TextStyle, modifier: Modifier) {
  Box(modifier.height(firstLineHeight(body)).width(node.size.dp), contentAlignment = Alignment.Center) {
    val color = colors.of(node.color)
    Canvas(Modifier.size(node.size.dp)) {
      if (node.filled) drawCircle(color) else drawCircle(color, radius = size.minDimension / 2 - 0.75.dp.toPx(), style = Stroke(1.5.dp.toPx()))
    }
  }
}

@Composable
private fun ScrollView(node: LensNode.Scroll, colors: LensColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
  CompositionLocalProvider(LocalReveal provides node.reveal) {
    if (node.orientation == ScrollOrientation.HORIZONTAL) {
      Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(node.gap.dp)) {
        CompositionLocalProvider(LocalSideways provides true) {
          node.children.forEach { NodeView(it, colors, body, onClick) }
        }
      }
    } else {
      val scroll = rememberScrollState()
      val reorder = rememberColumnReorder(node.children, node.gap, scroll)
      val list = remember(scroll) { ReorderList(scroll) }
      Column(modifier.then(reorder?.gesture ?: Modifier).then(list.place).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(node.gap.dp)) {
        CompositionLocalProvider(LocalList provides list) {
          node.children.forEachIndexed { index, it -> NodeView(it, colors, body, onClick, stacked(it).then(reorder?.item(index, it) ?: Modifier)) }
        }
      }
    }
  }
}

/**
 * The drag of the columns among [children] that have a `reorder`, among those with the same one as the column pressed; null when no child has one,
 * or where no "reorder" event can go, as in a popup or the footer.
 */
@Composable
private fun rememberColumnReorder(children: List<LensNode>, gap: Int, scroll: ScrollState?, around: ReorderList? = null): ColumnReorder? {
  val onReorder = LocalLensInput.current?.reorder ?: return null
  // Not remembered by children: a key compares by equals, which for these data classes walks every node under them on each new tree.
  val ids = children.mapNotNull { child -> (child as? LensNode.Column)?.takeIf { it.reorder != null }?.id }
  if (ids.isEmpty()) return null
  val state = rememberReorder(ids)
  // Kept across orders: a size reaches onSizeChanged only when it changes, not again for the state a new order brings.
  val heights = remember { HashMap<Int, Float>() }
  val gapPx = with(LocalDensity.current) { gap.dp.toPx() }
  val latest by rememberUpdatedState(children)
  val reorder by rememberUpdatedState(onReorder)
  return remember(state, gapPx, scroll, around) {
    ColumnReorder(state, heights, Modifier.reorderGesture(
      state,
      horizontal = false,
      scroll = scroll,
      slotsAt = { at -> columnSlots(latest, heights, gapPx, at) },
      onStart = {},
      onMove = { move -> reorder(move.key, move.before) },
      around = around,
    ))
  }
}

private class ColumnReorder(val state: ReorderState<String>, val heights: MutableMap<Int, Float>, val gesture: Modifier) {
  @Composable
  fun item(index: Int, child: LensNode): Modifier {
    val measured = Modifier.onSizeChanged { heights[index] = it.height.toFloat() }
    val id = (child as? LensNode.Column)?.takeIf { it.reorder != null }?.id ?: return measured
    return measured.reorderItem(state, id, horizontal = false)
  }
}

/** The columns with the same `reorder` as the child at [at], where each of [children] sits stacked [gap] apart. */
private fun columnSlots(children: List<LensNode>, heights: Map<Int, Float>, gap: Float, at: Float): List<ReorderSlot<String>> {
  var next = 0f
  val starts = FloatArray(children.size) { i -> next.also { next += (heights[i] ?: 0f) + gap } }
  val pressed = children.indices.firstOrNull { at >= starts[it] && at < starts[it] + (heights[it] ?: 0f) } ?: return emptyList()
  val group = (children[pressed] as? LensNode.Column)?.reorder ?: return emptyList()
  return children.indices.mapNotNull { i ->
    val column = (children[i] as? LensNode.Column)?.takeIf { it.reorder == group } ?: return@mapNotNull null
    column.id?.let { ReorderSlot(it, starts[i], heights[i] ?: 0f) }
  }
}

// A button in a list is as wide as the list, so that the whole row takes the click; in a row it is as wide as what it holds.
fun stacked(node: LensNode): Modifier =
  if (node is LensNode.Button || node is LensNode.Disclosure || node is LensNode.Checkbox || node is LensNode.Card || node is LensNode.Slider) Modifier.fillMaxWidth() else Modifier

// The list a column sits in, which a drag of what the column holds scrolls.
private val LocalList = compositionLocalOf<ReorderList?> { null }

private val LocalReveal = compositionLocalOf<String?> { null }

// Not the panel's colour alone: a part that paints the colour behind it, as a dot hides the lines under it, would show the panel's colour as a ring on a button's or a card's fill.
private val LocalLensBehind = compositionLocalOf<Color?> { null }

@Composable
private fun Over(fill: Color, colors: LensColors, content: @Composable () -> Unit) {
  val behind = LocalLensBehind.current ?: colors.background
  CompositionLocalProvider(LocalLensBehind provides fill.compositeOver(behind), content = content)
}

// Inside a horizontal list the width has no end, and a part weighted to share the width left would get none and not draw.
private val LocalSideways = compositionLocalOf { false }

/** Draws a lens's terminal by its id; the place that shows the lens provides it, since only it knows which lens's terminals to look up. */
val LocalLensTerminal = compositionLocalOf<@Composable (id: String, modifier: Modifier) -> Unit> { { _, _ -> } }

/** Draws a header button; only the header provides it, since only the app knows what each button opens and how it looks. */
val LocalLensHeaderButton = compositionLocalOf<@Composable (node: LensNode.HeaderButton, modifier: Modifier) -> Unit> { { _, _ -> } }

/** Whether a lens's Markdown and diff views are drawn; only the right panel and side lenses set it, since a popup or the footer has no height left for them to take. */
val LocalLensShowsDocuments = compositionLocalOf { false }

/** Draws the icon of a coding agent by its app; the window provides it, since the icons the user put in nikol's folder are read there. */
val LocalLensAgentIcon = compositionLocalOf<@Composable (app: String, modifier: Modifier) -> Unit> { { _, _ -> } }

/**
 * [reorder] gets the id of a column dragged into another place and the id of the column it now sits before, or null at the end.
 * Without it, as in a popup or the footer, which have no room to drag in, no column is dragged.
 */
class LensInput(
  val select: (id: String, item: String) -> Unit,
  val change: (id: String, value: Int) -> Unit,
  val reorder: ((id: String, before: String?) -> Unit)? = null,
) {
  fun withoutReorder(): LensInput = LensInput(select, change)
}

val LocalLensInput = compositionLocalOf<LensInput?> { null }

val LocalLensOpenLink = staticCompositionLocalOf<(String) -> Unit> { { url -> openLensLink(url) } }

/** Sends a button's menu item to the lens; without it, as in a popup or the footer, a button opens no menu. */
val LocalLensMenu = compositionLocalOf<((button: String, item: String) -> Unit)?> { null }

/** Where a text field's text goes and whether it has the keyboard; only the sidebar and a popup provide it, so that no other lens's field takes the keyboard from the terminal. */
/** The steps every spinner of a tree turns by, so that several working agents step on one timer and redraw the window once a step. */
val LocalLensSpinSteps = compositionLocalOf<IntState?> { null }

/** Gives [content] one step count for the spinners of [tree], counting only while it holds one, unless one is given already. */
@Composable
fun SharedSpinSteps(tree: LensNode?, content: @Composable () -> Unit) {
  if (LocalLensSpinSteps.current != null) return content()
  val spins = remember(tree) { tree != null && hasSpinner(tree) }
  CompositionLocalProvider(LocalLensSpinSteps provides rememberSpinSteps(running = spins), content = content)
}

class LensTextFieldHost(
  /** Gets whether the user ended the field, with Return or by leaving it, rather than the field going with its tree. */
  val submit: (id: String, text: String, byUser: Boolean) -> Unit,
  val cancel: (id: String) -> Unit,
  /** Gets the field's id and whether it took the keyboard or let go of it. */
  val focused: (id: String, focused: Boolean) -> Unit,
  /** Given by a popup: the field then sends its text here as it changes, never ends by itself, and leaves Return and Escape to the popup. */
  val change: ((id: String, text: String) -> Unit)? = null,
  /** Whether the IME composes in the field, for a popup that must leave every key to it meanwhile. */
  val composing: (Boolean) -> Unit = {},
)

val LocalLensTextField = compositionLocalOf<LensTextFieldHost?> { null }

/** The wall clock an age counts from; tests replace it. */
val LocalLensClock = staticCompositionLocalOf<() -> Long> { { Clock.System.now().toEpochMilliseconds() } }

/** Draws a lens's web view; only the right panel and side lenses provide it, so a popup or the footer leaves the place empty. */
val LocalLensWebView = compositionLocalOf<@Composable (node: LensNode.WebView, modifier: Modifier) -> Unit> { { _, _ -> } }

@Composable
private fun ButtonView(node: LensNode.Button, colors: LensColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val reveal = remember { BringIntoViewRequester() }
  val revealed = LocalReveal.current == node.id
  // The id too: a list that puts another row where the revealed one was, as a chooser does on each letter, reveals it again after the user scrolled away.
  LaunchedEffect(revealed, node.id) { if (revealed) reveal.bringIntoView() }
  val fill = colors.of("fg").copy(alpha = if (node.selected) 0.14f else if (hovered) 0.06f else 0f)
  val shape = remember(node.joinAbove, node.joinBelow) { joinedShape(node.joinAbove, node.joinBelow) }
  val onMenu = LocalLensMenu.current
  val content: @Composable () -> Unit = {
    // A button inside another takes its own clicks: the inner tap detector consumes the press before the outer one sees it.
    Column(
      modifier
        .bringIntoViewRequester(reveal)
        .background(fill, shape)
        .hoverable(hover)
        .macTap { onClick(node.id) },
    ) {
      Over(fill, colors) { node.children.forEach { NodeView(it, colors, body, onClick, stacked(it)) } }
    }
  }
  val withMenu: @Composable () -> Unit = if (onMenu == null || node.menu.isEmpty()) {
    content
  } else {
    { LensMenuArea({ node.menu.map { item -> item.label to { onMenu(node.id, item.id) } } }) { content() } }
  }
  MacTooltip(node.tooltip, body.copy(fontSize = LocalInterfaceText.current.type.note.sp), colors.background, colors.of("fg").copy(alpha = 0.18f)) { withMenu() }
}

// Where no menu item can be sent, as in a popup or the footer, it shows its children and opens nothing, as a button's own menu does not open there.
@Composable
private fun MenuButtonView(node: LensNode.MenuButton, colors: LensColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
  val onMenu = LocalLensMenu.current
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  // Closed when the lens draws other items: the row under the pointer would otherwise become another item just before the click.
  var open by remember(node.id, node.items) { mutableStateOf(false) }
  // The press that closes the open menu is also a click on the button when it lands there, and would open the menu again.
  var closedByPressHere by remember { mutableStateOf(false) }
  LaunchedEffect(hovered) { if (!hovered) closedByPressHere = false }
  var height by remember { mutableIntStateOf(0) }
  val fill = colors.of("fg").copy(alpha = if (open) 0.14f else if (hovered) 0.06f else 0f)
  // The tooltip stays the same while the menu is open: without a text, MacTooltip draws its content from another place, which would build the button anew under the press that closes the menu.
  MacTooltip(node.tooltip, body.copy(fontSize = LocalInterfaceText.current.type.note.sp), colors.background, colors.of("fg").copy(alpha = 0.18f)) {
    Box(modifier) {
      Column(
        Modifier
          .onSizeChanged { height = it.height }
          .background(fill, Corners.controlShape)
          .hoverable(hover)
          .macTap { if (closedByPressHere) closedByPressHere = false else if (onMenu != null && node.items.isNotEmpty()) open = true },
      ) {
        Over(fill, colors) { node.children.forEach { NodeView(it, colors, body, onClick, stacked(it)) } }
      }
      if (open && onMenu != null) {
        val close = {
          open = false
          closedByPressHere = hovered
        }
        CompositionLocalProvider(LocalMacColors provides colors.mac) {
          MacMenuPopup(node.items.map { MacMenuChoice(it.label, it.checked) }, IntOffset(0, height), "lens-menu-${node.id}", close) { index ->
            open = false
            node.items.getOrNull(index)?.let { onMenu(node.id, it.id) }
          }
        }
      }
    }
  }
}

private fun joinedShape(above: Boolean, below: Boolean): Shape {
  if (!above && !below) return Corners.controlShape
  val top = if (above) 0.dp else Corners.control
  val bottom = if (below) 0.dp else Corners.control
  return RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
}

// Each age waits on its own: the wait is a minute at most and only while it shows, and one timer for the whole tree would recompose every age at once.
@Composable
private fun AgeView(node: LensNode.Age, colors: LensColors, body: TextStyle, modifier: Modifier) {
  val clock = LocalLensClock.current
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
    style = body.copy(color = node.color?.let(colors::of) ?: colors.of("fg").copy(alpha = 0.5f), fontSize = LocalInterfaceText.current.type.note.sp).withFontSize(node.fontSize),
    maxLines = 1,
    softWrap = false,
    modifier = modifier,
  )
}

@Composable
private fun IconView(node: LensNode.Icon, colors: LensColors, modifier: Modifier) {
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
      "sort" -> {
        val stroke = w * 0.06f
        drawLine(color, Offset(w * 0.22f, h * 0.36f), Offset(w * 0.78f, h * 0.36f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.22f, h * 0.5f), Offset(w * 0.62f, h * 0.5f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.22f, h * 0.64f), Offset(w * 0.46f, h * 0.64f), stroke, StrokeCap.Round)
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

// One painter for each icon and density, shared by every node that shows it: a list of rows with the same icon would otherwise parse the file once per row.
// Read and written in composition alone, which runs on one thread; kept to a few, since a replaced lens's icons stay until newer ones push them out.
private object SvgPainters {
  private const val MAX_PAINTERS = 64
  // The size is part of the key so that a painter is drawn at one size only, whatever it keeps from its last drawing.
  private data class Key(val svg: String, val size: Int, val density: Float, val fontScale: Float)

  private val painters = LinkedHashMap<Key, Painter?>()

  fun of(svg: String, size: Int, density: Density): Painter? {
    val key = Key(svg, size, density.density, density.fontScale)
    if (key in painters) return painters[key]
    val painter = runCatching { svg.encodeToByteArray().decodeToSvgPainter(density) }.getOrNull()
    if (painters.size >= MAX_PAINTERS) painters.remove(painters.keys.first())
    painters[key] = painter
    return painter
  }
}

// Tinted rather than drawn in the file's own colours, so that a lens's icon follows the theme as the built-in ones do.
@Composable
private fun SvgIconView(svg: String, size: Int, color: Color, modifier: Modifier) {
  val density = LocalDensity.current
  val painter = remember(svg, size, density) { SvgPainters.of(svg, size, density) }
  if (painter == null) {
    Spacer(modifier.size(size.dp))
    return
  }
  Image(painter, contentDescription = null, modifier.size(size.dp), colorFilter = ColorFilter.tint(color))
}

@Composable
private fun SpinnerView(node: LensNode.Spinner, colors: LensColors, modifier: Modifier) {
  val track = node.track?.let { colors.of(it).copy(alpha = 0.5f) } ?: colors.of("dim").copy(alpha = 0.4f)
  SpinnerRing(LocalLensSpinSteps.current ?: rememberSpinSteps(), colors.of(node.color ?: "status.inProgress"), track, strokeRatio = node.stroke.toFloat(), modifier.size(node.size.dp))
}

// Lines run the full height of a row, and rows sit with no gap between them, so the lines of a tree meet from row to row.
@Composable
private fun ItemView(node: LensNode.Item, colors: LensColors, body: TextStyle, modifier: Modifier) {
  val line = colors.of("dim").copy(alpha = 0.45f)
  val background = LocalLensBehind.current ?: colors.background
  val dot = node.dot
  val dotColor = dot?.let { colors.of(it.color) }
  val depth = node.rails.size
  val title = body.copy(color = colors.of(node.titleColor)).withFontSize(node.fontSize).withLineHeight(node.lineHeight)
  val firstLine = firstLineHeight(body.withFontSize(node.fontSize))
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
        style = title,
        maxLines = lineLimit(node.maxLines),
        overflow = TextOverflow.Ellipsis,
      )
      if (node.note.isNotEmpty()) {
        BasicText(
          node.note,
          style = body.copy(color = colors.of("dim"), fontSize = LocalInterfaceText.current.type.small.sp).withFontSize(node.noteFontSize).withLineHeight(node.lineHeight),
          maxLines = lineLimit(node.noteMaxLines),
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun ProgressView(node: LensNode.Progress, colors: LensColors, modifier: Modifier) {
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
private fun RailView(node: LensNode.Rail, colors: LensColors, body: TextStyle, modifier: Modifier) {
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

fun TextStyle.withFontSize(size: Int?): TextStyle = size?.let { copy(fontSize = it.sp) } ?: this

private fun lineLimit(maxLines: Int): Int = if (maxLines > 0) maxLines else Int.MAX_VALUE

// Measured rather than fixed, so that a dot or a branch stays level with the first line of text at any interface font size.
@Composable
private fun firstLineHeight(style: TextStyle): Dp {
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  return remember(style, density) { with(density) { measurer.measure("H", style).size.height.toDp() } }
}

private data class Sides(val left: Int, val right: Int)

private fun LensNode.Panel.sides(default: Int) = (paddingX ?: default).let { Sides(paddingLeft ?: it, paddingRight ?: it) }

private fun LensNode.Column.sides() = paddingOf(padding, paddingX, paddingY, paddingLeft, paddingRight)

private fun LensNode.Row.sides() = paddingOf(padding, paddingX, paddingY, paddingLeft, paddingRight)

private fun paddingOf(padding: Int, x: Int?, y: Int?, left: Int?, right: Int?): PaddingValues {
  val sides = x ?: padding
  val ends = (y ?: padding).dp
  return PaddingValues(start = (left ?: sides).dp, top = ends, end = (right ?: sides).dp, bottom = ends)
}

@Composable
private fun TabsView(node: LensNode.Tabs, colors: LensColors, body: TextStyle, modifier: Modifier) {
  val input = LocalLensInput.current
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
private fun SelectView(node: LensNode.Select, colors: LensColors, modifier: Modifier) {
  val input = LocalLensInput.current
  val chosen = node.items.firstOrNull { it.id == node.selected }
  CompositionLocalProvider(LocalMacColors provides colors.mac) {
    ChoicePicker<LensNode.Choice?>(
      chosen,
      node.items,
      { it?.label.orEmpty() },
      "lens-select-${node.id}",
      { choice -> choice?.let { input?.select(node.id, it.id) } },
      modifier,
      enabled = input != null && node.items.isNotEmpty(),
      takesFocus = false,
    )
  }
}

// The whole row takes the click, label and all, as a checkbox's label does in macOS; it never takes the keyboard focus, as a switch does not.
@Composable
private fun CheckboxView(node: LensNode.Checkbox, colors: LensColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
  Row(modifier.macTap { onClick(node.id) }, horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
    CompositionLocalProvider(LocalMacColors provides colors.mac) { MacCheckbox(node.checked) }
    if (node.label.isNotEmpty()) BasicText(node.label, style = body, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun BadgeView(node: LensNode.Badge, colors: LensColors, body: TextStyle, modifier: Modifier) {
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
private fun CardView(node: LensNode.Card, colors: LensColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier) {
  val fill = colors.of("fg").copy(alpha = 0.04f)
  Column(
    modifier
      .clip(Corners.surfaceShape)
      .background(fill)
      .border(0.5.dp, colors.mac.border, Corners.surfaceShape)
      .padding(node.padding.dp),
    verticalArrangement = Arrangement.spacedBy(node.gap.dp),
  ) {
    Over(fill, colors) { node.children.forEach { NodeView(it, colors, body, onClick, stacked(it)) } }
  }
}

@Composable
private fun CircularProgressView(node: LensNode.CircularProgress, colors: LensColors, modifier: Modifier) {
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

// While dragged, and after until the lens first gives a value other than the one it had at the release, the knob shows where it was dragged.
// The lens's answers to a drag arrive late, and following each would pull the knob back to a value the pointer already left.
@Composable
private fun SliderView(node: LensNode.Slider, colors: LensColors, modifier: Modifier) {
  val input = LocalLensInput.current
  val lensValue by rememberUpdatedState(node.value)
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
          valueAtRelease = lensValue
          holding = true
        }
      },
    )
  }
}

@Composable
private fun LinkView(node: LensNode.Link, colors: LensColors, body: TextStyle, modifier: Modifier) {
  val url = node.url
  if (url == null) {
    BasicText(node.text, style = body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
    return
  }
  val open = LocalLensOpenLink.current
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
