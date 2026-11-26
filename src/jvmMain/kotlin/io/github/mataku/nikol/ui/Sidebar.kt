package io.github.mataku.nikol.ui

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.agent.AgentMark
import io.github.mataku.nikol.agent.AgentRow
import io.github.mataku.nikol.state.AgentGroup
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.terminal.Theme
import kotlin.math.floor

val SIDEBAR_WIDTH = 200.dp
private val HEADER_BUTTON_SIZE = 22.dp
private val AGENT_INDENT = 14.dp
private val AGENT_ICON_SIZE = 16.dp
private const val CLAUDE_CODE_COLOR = 0xD97757
private const val CLAUDE_CODE = "claude-code"
private const val CODEX = "codex"
private val ICON_APPS = setOf(CLAUDE_CODE, CODEX)
private const val CODEX_COLOR = 0xECEEF0
private const val CAT_EYE_COLOR = 0x283137
private val CAT_NOSE_COLOR = Color(0xFFF0A0B4)

// Taps go through pointerInput rather than clickable: clickable is focusable and could keep the focus away from the terminal.
@Composable
fun Sidebar(state: AppState, theme: Theme, onCommand: (Command) -> Unit, modifier: Modifier = Modifier) {
  val foreground = Color(opaque(theme.foreground))
  val text = TextStyle(color = foreground, fontSize = 13.sp)
  val heading = text.copy(color = foreground.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
  Column(modifier.background(Color(opaque(theme.background))).background(foreground.copy(alpha = 0.05f))) {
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
                .background(if (workspace.id == state.activeWorkspace) foreground.copy(alpha = 0.14f) else Color.Transparent)
                .selects(workspace.id, onCommand)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
              BasicText(state.workspaceName(workspace), style = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }
    val groups = state.agentGroups
    if (groups.isNotEmpty()) {
      Column(Modifier.weight(1f).fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(foreground.copy(alpha = 0.12f)))
        BasicText("Agents", style = heading, modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(bottom = 6.dp)) {
          items(agentLines(groups)) { line -> AgentLineView(line, theme, text, heading, onCommand) }
        }
      }
    }
  }
}

private sealed interface AgentLine {
  val workspace: WorkspaceId

  data class Group(override val workspace: WorkspaceId, val name: String) : AgentLine

  data class Agent(override val workspace: WorkspaceId, val row: AgentRow, val depth: Int) : AgentLine
}

private fun agentLines(groups: List<AgentGroup>): List<AgentLine> = buildList {
  fun add(workspace: WorkspaceId, row: AgentRow, depth: Int) {
    add(AgentLine.Agent(workspace, row, depth))
    row.children.forEach { add(workspace, it, depth + 1) }
  }
  for (group in groups) {
    add(AgentLine.Group(group.workspace, group.name))
    group.agents.forEach { add(group.workspace, it, 0) }
  }
}

@Composable
private fun AgentLineView(line: AgentLine, theme: Theme, text: TextStyle, heading: TextStyle, onCommand: (Command) -> Unit) {
  val row = Modifier.fillMaxWidth().padding(horizontal = 6.dp).selects(line.workspace, onCommand)
  when (line) {
    is AgentLine.Group -> BasicText(
      line.name,
      style = heading,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = row.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 3.dp),
    )

    is AgentLine.Agent -> Column(row.padding(start = 10.dp + AGENT_INDENT * line.depth, end = 10.dp, top = 3.dp, bottom = 3.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        AgentIcon(line.row.app, Modifier.padding(end = 6.dp))
        BasicText(
          line.row.name,
          style = text,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        BasicText(
          "●",
          style = text.copy(color = Color(opaque(markColor(line.row.mark, theme))), fontSize = 10.sp),
          modifier = Modifier.padding(start = 6.dp),
        )
      }
      if (line.row.message.isNotEmpty()) {
        BasicText(
          line.row.message,
          style = text.copy(color = text.color.copy(alpha = 0.6f), fontSize = 11.sp),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(start = if (line.row.app in ICON_APPS) AGENT_ICON_SIZE + 6.dp else 0.dp),
        )
      }
    }
  }
}

// A cat of our own rather than the services' logos or mascots: their brand guidelines allow no use without approval.
@Composable
private fun AgentIcon(app: String, modifier: Modifier) {
  val fur = when (app) {
    CLAUDE_CODE -> CLAUDE_CODE_COLOR
    CODEX -> CODEX_COLOR
    else -> return
  }
  Canvas(modifier.size(AGENT_ICON_SIZE)) { drawCat(Color(opaque(fur)), Color(opaque(CAT_EYE_COLOR))) }
}

private val CAT = listOf(
  "#.....#",
  "##...##",
  "#######",
  "#o###o#",
  "###p###",
  "#######",
  ".#####.",
)

private fun DrawScope.drawCat(fur: Color, eye: Color) {
  // Whole pixels: fractional cells leave anti-aliased seams between the dots.
  val cell = floor(size.minDimension / CAT.size).coerceAtLeast(1f)
  val left = floor((size.width - cell * CAT.first().length) / 2)
  val top = floor((size.height - cell * CAT.size) / 2)
  CAT.forEachIndexed { y, row ->
    row.forEachIndexed { x, pixel ->
      val color = when (pixel) {
        '#' -> fur
        'o' -> eye
        'p' -> CAT_NOSE_COLOR
        else -> return@forEachIndexed
      }
      drawRect(color, Offset(left + x * cell, top + y * cell), Size(cell, cell))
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

private fun Modifier.selects(workspace: WorkspaceId, onCommand: (Command) -> Unit): Modifier =
  pointerInput(workspace) { detectTapGestures { onCommand(Command.SelectWorkspace(workspace)) } }
