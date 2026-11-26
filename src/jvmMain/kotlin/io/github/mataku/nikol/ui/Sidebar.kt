package io.github.mataku.nikol.ui

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.agent.AgentMark
import io.github.mataku.nikol.agent.AgentRow
import io.github.mataku.nikol.state.AgentGroup
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.terminal.Theme
import kotlinx.coroutines.delay
import kotlin.math.floor

val SIDEBAR_WIDTH = 200.dp
private val HEADER_BUTTON_SIZE = 22.dp
private val AGENT_INDENT = 14.dp
private val AGENT_ICON_WIDTH = 14.dp
private val AGENT_ICON_HEIGHT = 11.dp
private val MARK_SIZE = 8.dp
private val ROW_SHAPE = RoundedCornerShape(6.dp)
private const val SPIN_STEP_MS = 125L
private const val SPIN_STEP_DEGREES = 45f
private const val CLAUDE_CODE_COLOR = 0xD97757
private const val CLAUDE_CODE = "claude-code"
private const val CODEX = "codex"
private const val CODEX_COLOR = 0xECEEF0

// Taps go through pointerInput rather than clickable: clickable is focusable and could keep the focus away from the terminal.
@Composable
fun Sidebar(state: AppState, theme: Theme, onCommand: (Command) -> Unit, modifier: Modifier = Modifier, topInset: Dp = 0.dp) {
  val foreground = Color(opaque(theme.foreground))
  val text = TextStyle(color = foreground, fontSize = 13.sp)
  val heading = text.copy(color = foreground.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
  Column(modifier.background(Color(opaque(theme.chrome))).padding(top = topInset)) {
    Column(Modifier.weight(1f).fillMaxWidth()) {
      Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BasicText("Workspaces", style = heading, modifier = Modifier.weight(1f))
        Box(
          Modifier.size(HEADER_BUTTON_SIZE).pointerInput(Unit) { detectTapGestures { onCommand(Command.CreateWorkspace()) } },
          contentAlignment = Alignment.Center,
        ) {
          BasicText("+", style = text.copy(color = foreground.copy(alpha = 0.8f), fontSize = 16.sp))
        }
      }
      LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp)) {
        items(state.workspaces, key = { it.id.value }) { workspace ->
          ContextMenuArea(items = { listOf(ContextMenuItem("Close Workspace") { onCommand(Command.CloseWorkspace(workspace.id)) }) }) {
            Box(
              Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp)
                .background(if (workspace.id == state.activeWorkspace) foreground.copy(alpha = 0.14f) else Color.Transparent, ROW_SHAPE)
                .runs(Command.SelectWorkspace(workspace.id), onCommand)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
              BasicText(state.workspaceName(workspace), style = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }
    val groups = state.agentGroups
    val spin = remember { mutableIntStateOf(0) }
    if (groups.any { group -> group.agents.any { it.row.isWorking } }) {
      LaunchedEffect(Unit) {
        while (true) {
          delay(SPIN_STEP_MS)
          spin.intValue++
        }
      }
    }
    Column(Modifier.weight(1f).fillMaxWidth()) {
      Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(1.dp).background(foreground.copy(alpha = 0.12f)))
      BasicText("Agents", style = heading, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
      LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(bottom = 6.dp)) {
        items(agentLines(groups)) { line -> AgentLineView(line, theme, text, heading, spin, onCommand) }
      }
    }
  }
}

private sealed interface AgentLine {
  val select: Command

  data class Group(val workspace: WorkspaceId, val name: String) : AgentLine {
    override val select: Command get() = Command.SelectWorkspace(workspace)
  }

  data class Agent(val tab: TabId, val row: AgentRow, val depth: Int) : AgentLine {
    override val select: Command get() = Command.SelectTab(tab)
  }
}

private fun agentLines(groups: List<AgentGroup>): List<AgentLine> = buildList {
  fun add(tab: TabId, row: AgentRow, depth: Int) {
    add(AgentLine.Agent(tab, row, depth))
    row.children.forEach { add(tab, it, depth + 1) }
  }
  for (group in groups) {
    add(AgentLine.Group(group.workspace, group.name))
    group.agents.forEach { add(it.tab, it.row, 0) }
  }
}

@Composable
private fun AgentLineView(line: AgentLine, theme: Theme, text: TextStyle, heading: TextStyle, spin: IntState, onCommand: (Command) -> Unit) {
  val row = Modifier.fillMaxWidth().padding(horizontal = 6.dp).runs(line.select, onCommand)
  when (line) {
    is AgentLine.Group -> BasicText(
      line.name,
      style = heading,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = row.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 3.dp),
    )

    is AgentLine.Agent -> Row(
      row.padding(start = 10.dp + AGENT_INDENT * line.depth, end = 10.dp, top = 3.dp, bottom = 3.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      AgentIcon(line.row.app, Modifier.padding(end = 6.dp))
      Column(Modifier.weight(1f)) {
        BasicText(line.row.name, style = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (line.row.message.isNotEmpty()) {
          BasicText(
            line.row.message,
            style = text.copy(color = text.color.copy(alpha = 0.6f), fontSize = 11.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      val mark = Color(opaque(markColor(line.row.mark, theme)))
      val markModifier = Modifier.padding(start = 6.dp).size(MARK_SIZE)
      when (line.row.mark) {
        AgentMark.IDLE -> Spacer(markModifier)

        AgentMark.WORKING -> {
          val track = Color(opaque(theme.agentMarks.idle)).copy(alpha = 0.5f)
          // Turned by the layer, which reads spin only while drawing: the ring is not redrawn and the row is not recomposed on each step.
          Canvas(markModifier.graphicsLayer { rotationZ = spin.intValue * SPIN_STEP_DEGREES }) {
            val stroke = size.minDimension * 0.22f
            val ring = Stroke(stroke, cap = StrokeCap.Round)
            val topLeft = Offset(stroke / 2, stroke / 2)
            val ringSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 0f, 360f, false, topLeft, ringSize, style = Stroke(stroke))
            drawArc(mark, -90f, 90f, false, topLeft, ringSize, style = ring)
          }
        }

        // A circle rather than the ● glyph: the glyph sits on the text baseline and is off center.
        else -> Canvas(markModifier) { drawCircle(mark) }
      }
    }
  }
}

// Generic shapes rather than the services' logos: their brand guidelines allow no use without approval, altered copies included.
// The asterisk is the glyph Claude Code itself puts in the terminal title, and the prompt stands for a command line tool.
@Composable
private fun AgentIcon(app: String, modifier: Modifier) {
  val (pixels, color) = when (app) {
    CLAUDE_CODE -> SPARK to CLAUDE_CODE_COLOR
    CODEX -> PROMPT to CODEX_COLOR
    else -> return
  }
  Canvas(modifier.size(AGENT_ICON_WIDTH, AGENT_ICON_HEIGHT)) { drawPixels(pixels, Color(opaque(color))) }
}

private val SPARK = listOf(
  "#..#..#",
  ".#.#.#.",
  "..###..",
  "#######",
  "..###..",
  ".#.#.#.",
  "#..#..#",
)

private val PROMPT = listOf(
  "##.......",
  ".##......",
  "..##.....",
  ".##......",
  "##.......",
  ".........",
  "....#####",
)

private fun DrawScope.drawPixels(pixels: List<String>, color: Color) {
  val columns = pixels.maxOf { it.length }
  // Whole pixels: fractional cells leave anti-aliased seams between the dots.
  val cell = floor(minOf(size.width / columns, size.height / pixels.size)).coerceAtLeast(1f)
  val left = floor((size.width - cell * columns) / 2)
  val top = floor((size.height - cell * pixels.size) / 2)
  pixels.forEachIndexed { y, row ->
    row.forEachIndexed { x, pixel ->
      if (pixel == '#') drawRect(color, Offset(left + x * cell, top + y * cell), Size(cell, cell))
    }
  }
}

private fun markColor(mark: AgentMark, theme: Theme): Int = when (mark) {
  AgentMark.BLOCKED -> theme.agentMarks.blocked
  AgentMark.ERROR_UNREAD -> theme.agentMarks.error
  AgentMark.IDLE_UNREAD -> theme.agentMarks.unread
  AgentMark.WORKING -> theme.agentMarks.working
  AgentMark.IDLE -> theme.agentMarks.idle
}

private fun Modifier.runs(command: Command, onCommand: (Command) -> Unit): Modifier =
  pointerInput(command) { detectTapGestures { onCommand(command) } }
