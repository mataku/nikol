package io.github.mataku.nikol.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.mod.ModNode
import io.github.mataku.nikol.mod.ModPanel
import io.github.mataku.nikol.terminal.Theme
import kotlin.math.floor

val MOD_PANEL_WIDTH = 280.dp
private val ITEM_STEP = 18.dp
private val ITEM_CENTER = 7.dp
private val ITEM_PADDING = 5.dp

// The middle of the title's first line: the row's top padding plus half the line height of 13sp text.
private val ITEM_DOT_Y = 14.dp
private val RAIL_STEP = 20.dp
// The centre of a parent item's 10dp dot, which starts its row.
private val RAIL_CENTER = 5.dp

@Composable
fun ModPanelView(panel: ModPanel, theme: Theme, onClick: (String) -> Unit, modifier: Modifier = Modifier, topInset: Dp = 0.dp) {
  val colors = ModColors(theme)
  val body = TextStyle(color = colors.of("fg"), fontSize = 13.sp)
  val heading = body.copy(color = colors.of("fg").copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
  Column(modifier.background(Color(opaque(theme.chrome)))) {
    Box(Modifier.fillMaxWidth().height(if (topInset > 0.dp) topInset else 28.dp).padding(start = 16.dp), contentAlignment = Alignment.CenterStart) {
      BasicText(panel.name, style = heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
      panel.tree?.let { NodeView(it, colors, body, onClick) }
    }
    panel.error?.let { error ->
      BasicText(
        error,
        style = body.copy(color = colors.of("status.blocked"), fontSize = 11.sp),
        maxLines = 8,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().background(colors.of("fg").copy(alpha = 0.06f)).padding(horizontal = 14.dp, vertical = 8.dp),
      )
    }
  }
}

/** Mods name colors instead of giving values, so that a theme change reaches them and they cannot pick unreadable pairs. */
private class ModColors(private val theme: Theme) {
  val background: Color get() = Color(opaque(theme.chrome))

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
private fun NodeView(node: ModNode, colors: ModColors, body: TextStyle, onClick: (String) -> Unit, modifier: Modifier = Modifier) {
  when (node) {
    is ModNode.Column -> Column(modifier.padding(node.padding.dp), verticalArrangement = Arrangement.spacedBy(node.gap.dp)) {
      node.children.forEach { NodeView(it, colors, body, onClick) }
    }
    is ModNode.Row -> Row(
      modifier.height(IntrinsicSize.Min).padding(node.padding.dp),
      horizontalArrangement = Arrangement.spacedBy(node.gap.dp),
      verticalAlignment = Alignment.Top,
    ) {
      node.children.forEach { child ->
        val grows = child is ModNode.Column || child is ModNode.Text
        NodeView(child, colors, body, onClick, if (grows) Modifier.weight(1f) else Modifier)
      }
    }
    is ModNode.Text -> BasicText(
      node.text,
      style = when (node.style) {
        io.github.mataku.nikol.mod.TextStyle.HEADING -> body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        io.github.mataku.nikol.mod.TextStyle.DIM -> body.copy(color = colors.of("dim"), fontSize = 12.sp)
        io.github.mataku.nikol.mod.TextStyle.BODY -> body
      }.let { style -> node.color?.let { style.copy(color = colors.of(it)) } ?: style },
      maxLines = if (node.maxLines > 0) node.maxLines else Int.MAX_VALUE,
      overflow = TextOverflow.Ellipsis,
      modifier = modifier,
    )
    is ModNode.Dot -> Box(modifier.height(18.dp).width(node.size.dp), contentAlignment = Alignment.Center) {
      val color = colors.of(node.color)
      Canvas(Modifier.size(node.size.dp)) {
        if (node.filled) drawCircle(color) else drawCircle(color, radius = size.minDimension / 2 - 0.75.dp.toPx(), style = Stroke(1.5.dp.toPx()))
      }
    }
    is ModNode.Progress -> ProgressView(node, colors, modifier)
    is ModNode.Rail -> RailView(node, colors, modifier)
    is ModNode.Item -> ItemView(node, colors, body, modifier)
    is ModNode.Scroll -> Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(node.gap.dp)) {
      node.children.forEach { NodeView(it, colors, body, onClick) }
    }
    is ModNode.Button -> Column(
      modifier
        .fillMaxWidth()
        .background(Color.Transparent, RoundedCornerShape(6.dp))
        .pointerInput(node.id) { detectTapGestures { onClick(node.id) } },
    ) {
      node.children.forEach { NodeView(it, colors, body, onClick) }
    }
    is ModNode.Spacer -> Spacer(modifier.size(node.size.dp))
  }
}

// Lines run the full height of a row, and rows sit with no gap between them, so the lines of a tree meet from row to row.
@Composable
private fun ItemView(node: ModNode.Item, colors: ModColors, body: TextStyle, modifier: Modifier) {
  val line = colors.of("dim").copy(alpha = 0.45f)
  val background = colors.background
  val dot = node.dot
  val dotColor = dot?.let { colors.of(it.color) }
  val depth = node.rails.size
  Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Canvas(Modifier.width(ITEM_STEP * (depth + 1)).fillMaxHeight()) {
      val step = ITEM_STEP.toPx()
      val stroke = 1.dp.toPx()
      val dotY = ITEM_DOT_Y.toPx()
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
    Column(Modifier.weight(1f).padding(vertical = ITEM_PADDING), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      BasicText(node.title, style = body.copy(color = colors.of(node.titleColor)), maxLines = 2, overflow = TextOverflow.Ellipsis)
      if (node.note.isNotEmpty()) BasicText(node.note, style = body.copy(color = colors.of("dim"), fontSize = 12.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun ProgressView(node: ModNode.Progress, colors: ModColors, modifier: Modifier) {
  val total = node.segments.sumOf { it.share }.takeIf { it > 0 } ?: 1.0
  val segmentColors = node.segments.map { colors.of(it.color) }
  Canvas(modifier.fillMaxWidth().height(4.dp)) {
    val gap = if (size.width / node.segments.size.coerceAtLeast(1) >= 4f) 1f else 0f
    var start = 0.0
    node.segments.forEachIndexed { i, segment ->
      // Whole pixels at both ends: a fractional edge leaves an anti-aliased seam between thin segments.
      val left = floor(start / total * size.width).toFloat()
      start += segment.share
      val right = floor(start / total * size.width).toFloat()
      val width = right - left - if (i < node.segments.lastIndex) gap else 0f
      if (width > 0) drawRect(segmentColors[i], Offset(left, 0f), Size(width, size.height))
    }
  }
}

@Composable
private fun RailView(node: ModNode.Rail, colors: ModColors, modifier: Modifier) {
  val line = colors.of("dim").copy(alpha = 0.35f)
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
      val y = 9.dp.toPx()
      drawLine(line, Offset(x, 0f), Offset(x, y), stroke)
      drawLine(line, Offset(x, y), Offset(size.width, y), stroke)
    }
  }
}
