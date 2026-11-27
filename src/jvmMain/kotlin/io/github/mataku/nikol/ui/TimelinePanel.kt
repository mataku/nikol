package io.github.mataku.nikol.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.state.TimelinePlan
import io.github.mataku.nikol.state.TimelineRow
import io.github.mataku.nikol.state.TimelineStatus
import io.github.mataku.nikol.state.progressSegments
import io.github.mataku.nikol.state.timelineRows
import io.github.mataku.nikol.terminal.Theme
import kotlin.math.roundToInt

val TIMELINE_WIDTH = 280.dp
private val EDGE = 16.dp
private val BAR_HEIGHT = 4.dp
private val BAR_GAP = 2.dp
private val MIN_SEGMENT = 3.dp
private val INDENT = 20.dp
private val TEXT_OFFSET = 15.dp
private val DOT_Y = 15.dp
private val ROOT_DOT = 10.dp
private val SUBTASK_DOT = 7.dp
private val RAIL_WIDTH = 1.dp

private fun round(x: Double): Float = x.roundToInt().toFloat()

@Composable
fun TimelinePanel(plan: TimelinePlan, theme: Theme, modifier: Modifier = Modifier, stripHeight: Dp = TITLE_BAR_HEIGHT) {
  val foreground = Color(opaque(theme.foreground))
  val chrome = Color(opaque(theme.chrome))
  val heading = TextStyle(color = foreground.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
  Column(modifier.background(chrome)) {
    Box(Modifier.fillMaxWidth().height(stripHeight).padding(horizontal = EDGE), contentAlignment = Alignment.CenterStart) {
      BasicText("Timeline", style = heading)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = EDGE).padding(top = 6.dp, bottom = 12.dp)) {
      BasicText(
        plan.name,
        style = TextStyle(color = foreground, fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      ProgressBar(plan, theme, foreground, Modifier.padding(top = 10.dp).fillMaxWidth().height(BAR_HEIGHT))
      Row(Modifier.padding(top = 8.dp)) {
        BasicText("${plan.percent}%", style = TextStyle(color = foreground, fontSize = 12.sp, fontWeight = FontWeight.SemiBold))
        BasicText("${plan.done}/${plan.total} tasks", style = TextStyle(color = foreground.copy(alpha = 0.7f), fontSize = 12.sp), modifier = Modifier.padding(start = 6.dp))
      }
    }
    val rows = remember(plan) { timelineRows(plan) }
    LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
      items(rows, key = { it.task.id }) { row -> TaskRow(row, theme, foreground, chrome) }
    }
  }
}

@Composable
private fun ProgressBar(plan: TimelinePlan, theme: Theme, foreground: Color, modifier: Modifier) {
  val segments = remember(plan) { progressSegments(plan) }
  val pending = foreground.copy(alpha = 0.14f)
  Canvas(modifier) {
    val corner = CornerRadius(size.height / 2)
    val count = segments.size
    // Gaps go once a segment would get too thin to see, as in a plan of 200 leaves.
    val gap = BAR_GAP.toPx().takeIf { count > 1 && (size.width - it * (count - 1)) / count >= MIN_SEGMENT.toPx() } ?: 0f
    val width = size.width - gap * (count - 1)
    var share = 0.0
    segments.forEachIndexed { i, segment ->
      // Whole pixels: segments ending mid-pixel leave anti-aliased seams between them.
      val start = round(share * width + gap * i)
      share += segment.share
      val end = round(share * width + gap * i)
      if (end <= start) return@forEachIndexed
      val color = if (segment.status == TimelineStatus.PENDING) pending else statusColor(segment.status, theme)
      drawRoundRect(color, Offset(start, 0f), Size(end - start, size.height), if (gap > 0f) corner else CornerRadius.Zero)
    }
  }
}

@Composable
private fun TaskRow(row: TimelineRow, theme: Theme, foreground: Color, chrome: Color) {
  val task = row.task
  val titleColor = when (task.status) {
    TimelineStatus.DONE -> foreground.copy(alpha = 0.55f)
    TimelineStatus.IN_PROGRESS -> foreground
    else -> foreground.copy(alpha = 0.85f)
  }
  val rail = foreground.copy(alpha = 0.25f)
  val dot = statusColor(task.status, theme)
  Column(
    Modifier
      .fillMaxWidth()
      .drawBehind {
        drawRails(row, rail)
        drawDot(row, dot, chrome)
      }
      .padding(start = EDGE + INDENT * row.depth + TEXT_OFFSET, end = EDGE, top = 6.dp, bottom = 6.dp),
  ) {
    BasicText(task.title, style = TextStyle(color = titleColor, fontSize = 13.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
    task.note?.let {
      BasicText(
        it,
        style = TextStyle(color = foreground.copy(alpha = 0.6f), fontSize = 12.sp),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 2.dp),
      )
    }
  }
}

private fun DrawScope.railX(depth: Int): Float = (EDGE + ROOT_DOT / 2 + INDENT * depth).toPx()

private fun DrawScope.drawRails(row: TimelineRow, color: Color) {
  val width = RAIL_WIDTH.toPx()
  val dotY = DOT_Y.toPx()
  fun vertical(depth: Int, from: Float, to: Float) = drawLine(color, Offset(railX(depth), from), Offset(railX(depth), to), width)

  row.rails.forEachIndexed { depth, goesOn -> if (goesOn) vertical(depth, 0f, size.height) }
  val own = row.depth
  when {
    own > 0 && row.first -> {
      if (!row.rails[own - 1]) vertical(own - 1, 0f, dotY)
      drawLine(color, Offset(railX(own - 1), dotY), Offset(railX(own), dotY), width)
    }

    !row.first -> vertical(own, 0f, dotY)
  }
  if (!row.last || row.task.children.isNotEmpty()) vertical(own, dotY, size.height)
}

// The dot covers the rails behind it with the panel's color, so that an open ring does not show them through.
private fun DrawScope.drawDot(row: TimelineRow, color: Color, background: Color) {
  val radius = (if (row.depth == 0) ROOT_DOT else SUBTASK_DOT).toPx() / 2
  val center = Offset(railX(row.depth), DOT_Y.toPx())
  drawCircle(background, radius + RAIL_WIDTH.toPx(), center)
  if (row.task.status == TimelineStatus.PENDING) {
    val stroke = 1.5.dp.toPx()
    drawCircle(color, radius - stroke / 2, center, style = Stroke(stroke))
  } else {
    drawCircle(color, radius, center)
  }
}

private fun statusColor(status: TimelineStatus, theme: Theme): Color = Color(
  opaque(
    when (status) {
      TimelineStatus.PENDING -> theme.timeline.pending
      TimelineStatus.IN_PROGRESS -> theme.timeline.inProgress
      TimelineStatus.BLOCKED -> theme.timeline.blocked
      TimelineStatus.DONE -> theme.timeline.done
    },
  ),
)
