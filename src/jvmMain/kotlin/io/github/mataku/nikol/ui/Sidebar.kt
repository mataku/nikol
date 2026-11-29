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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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

val SIDEBAR_WIDTH = 200.dp
private val HEADER_BUTTON_SIZE = Spacing.xl
private val AGENT_INDENT = AGENT_LOGO_SIZE + Spacing.s
private val MARK_SIZE = Spacing.s
private const val SPIN_STEP_MS = 125L
private const val SPIN_STEP_DEGREES = 45f

// Taps go through pointerInput rather than clickable: clickable is focusable and could keep the focus away from the terminal.
@Composable
fun Sidebar(state: AppState, theme: Theme, onCommand: (Command) -> Unit, modifier: Modifier = Modifier, topInset: Dp = 0.dp) {
  val foreground = Color(opaque(theme.foreground))
  val type = LocalInterfaceText.current
  val text = type.style(type.type.body, foreground)
  val heading = type.style(type.type.small, foreground.copy(alpha = 0.7f), FontWeight.SemiBold)
  val groupName = type.style(type.type.small, foreground.copy(alpha = 0.5f))
  Column(modifier.background(Color(opaque(theme.chrome))).padding(top = topInset)) {
    Column(Modifier.weight(1f).fillMaxWidth()) {
      Row(
        Modifier.fillMaxWidth().padding(start = Spacing.l, end = Spacing.s, top = Spacing.m, bottom = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BasicText("Workspaces", style = heading, modifier = Modifier.weight(1f))
        Box(
          Modifier.size(HEADER_BUTTON_SIZE).pointerInput(Unit) { detectTapGestures { onCommand(Command.CreateWorkspace()) } },
          contentAlignment = Alignment.Center,
        ) {
          BasicText("+", style = text.copy(color = foreground.copy(alpha = 0.8f), fontSize = type.type.symbol.sp))
        }
      }
      LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = Spacing.xs)) {
        items(state.workspaces, key = { it.id.value }) { workspace ->
          ContextMenuArea(items = { listOf(ContextMenuItem("Close Workspace") { onCommand(Command.CloseWorkspace(workspace.id)) }) }) {
            Box(
              Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.xs)
                .highlighted(workspace.id == state.activeWorkspace, foreground)
                .runs(Command.SelectWorkspace(workspace.id), onCommand)
                .padding(horizontal = Spacing.m, vertical = Spacing.s),
            ) {
              BasicText(state.workspaceName(workspace), style = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }
    val groups = state.agentGroups
    val spin = remember { mutableIntStateOf(0) }
    if (groups.any { group -> group.agents.any { it.isWorking } }) {
      LaunchedEffect(Unit) {
        while (true) {
          delay(SPIN_STEP_MS)
          spin.intValue++
        }
      }
    }
    Column(Modifier.weight(1f).fillMaxWidth()) {
      Box(Modifier.fillMaxWidth().padding(horizontal = Spacing.m).height(1.dp).background(foreground.copy(alpha = 0.12f)))
      BasicText("Agents", style = heading, modifier = Modifier.padding(start = Spacing.l, top = Spacing.l, bottom = Spacing.xs))
      LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(bottom = Spacing.s)) {
        items(agentLines(groups, state::isShown)) { line -> AgentLineView(line, theme, text, groupName, spin, onCommand) }
      }
    }
  }
}

internal sealed interface AgentLine {
  val select: Command

  data class Group(val workspace: WorkspaceId, val name: String) : AgentLine {
    override val select: Command get() = Command.SelectWorkspace(workspace)
  }

  data class Agent(val tab: TabId, val row: AgentRow, val depth: Int, val shown: Boolean, val joinsAbove: Boolean = false, val joinsBelow: Boolean = false) : AgentLine {
    override val select: Command get() = Command.SelectTab(tab)
  }
}

internal fun agentLines(groups: List<AgentGroup>, isShown: (TabId) -> Boolean): List<AgentLine> = joined(buildList {
  fun add(tab: TabId, row: AgentRow, depth: Int) {
    add(AgentLine.Agent(tab, row, depth, isShown(tab)))
    row.children.forEach { add(tab, it, depth + 1) }
  }
  for (group in groups) {
    add(AgentLine.Group(group.workspace, group.name))
    for (agent in group.agents) {
      add(agent.tab, agent.row, 0)
      agent.workers.forEach { add(it.tab, it.row, 1) }
    }
  }
})

private fun joined(lines: List<AgentLine>): List<AgentLine> = lines.mapIndexed { index, line ->
  if (line !is AgentLine.Agent || !line.shown) return@mapIndexed line
  fun shownAt(at: Int) = (lines.getOrNull(at) as? AgentLine.Agent)?.shown == true
  line.copy(joinsAbove = shownAt(index - 1), joinsBelow = shownAt(index + 1))
}

@Composable
private fun AgentLineView(line: AgentLine, theme: Theme, text: TextStyle, groupName: TextStyle, spin: IntState, onCommand: (Command) -> Unit) {
  val row = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs)
  when (line) {
    is AgentLine.Group -> BasicText(
      line.name,
      style = groupName,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = row.runs(line.select, onCommand).padding(start = Spacing.m, end = Spacing.m, top = Spacing.s, bottom = Spacing.xs),
    )

    is AgentLine.Agent -> Row(
      row.highlighted(line.shown, text.color, agentShape(line)).runs(line.select, onCommand).padding(start = Spacing.m + AGENT_INDENT * line.depth, end = Spacing.m, top = Spacing.s, bottom = Spacing.s),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      AgentLogo(line.row.app, theme.isDark, Modifier.padding(end = Spacing.s))
      Column(Modifier.weight(1f)) {
        BasicText(line.row.name, style = if (line.shown) text else text.copy(color = groupName.color), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (line.row.message.isNotEmpty()) {
          BasicText(
            line.row.message,
            style = text.copy(color = text.color.copy(alpha = if (line.shown) 0.6f else 0.35f), fontSize = LocalInterfaceText.current.type.note.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      val mark = Color(opaque(markColor(line.row.mark, theme)))
      val markModifier = Modifier.padding(start = Spacing.s).size(MARK_SIZE)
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


private fun markColor(mark: AgentMark, theme: Theme): Int = when (mark) {
  AgentMark.BLOCKED -> theme.agentMarks.blocked
  AgentMark.ERROR_UNREAD -> theme.agentMarks.error
  AgentMark.IDLE_UNREAD -> theme.agentMarks.unread
  AgentMark.WORKING -> theme.agentMarks.working
  AgentMark.IDLE -> theme.agentMarks.idle
}

private fun Modifier.runs(command: Command, onCommand: (Command) -> Unit): Modifier =
  pointerInput(command) { detectTapGestures { onCommand(command) } }

private fun Modifier.highlighted(on: Boolean, foreground: Color, shape: Shape = Corners.controlShape): Modifier =
  background(if (on) foreground.copy(alpha = 0.14f) else Color.Transparent, shape)

private fun agentShape(line: AgentLine.Agent): Shape {
  val top = if (line.joinsAbove) 0.dp else Corners.control
  val bottom = if (line.joinsBelow) 0.dp else Corners.control
  return RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
}
