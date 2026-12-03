package io.github.mataku.nikol.ui

import io.github.mataku.nikol.ui.mac.SpinnerRing
import io.github.mataku.nikol.ui.mac.rememberSpinSteps
import io.github.mataku.nikol.ui.mac.macTap
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LongState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.agent.AgentMark
import io.github.mataku.nikol.chrome.AgentLine
import io.github.mataku.nikol.chrome.SidebarLine
import io.github.mataku.nikol.chrome.SidebarModel
import io.github.mataku.nikol.chrome.WorkspaceRow
import io.github.mataku.nikol.chrome.agentAge
import io.github.mataku.nikol.chrome.untilAgeChanges
import io.github.mataku.nikol.input.RenameKey
import io.github.mataku.nikol.input.renameKey
import io.github.mataku.nikol.settings.SidebarLayout
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.Theme
import kotlinx.coroutines.delay

private val HEADER_BUTTON_SIZE = Spacing.xl
private val AGENT_INDENT = AGENT_ICON_SIZE + Spacing.s
private val MARK_SLOT_SIZE = Spacing.grid(3)
private val MARK_DOT_SIZE = Spacing.s
private val NESTED_AGENT_INDENT = Spacing.m

// Taps go through macTap rather than macClickable: a clickable is focusable and could keep the focus away from the terminal.
@Composable
fun Sidebar(
  model: SidebarModel,
  theme: Theme,
  onCommand: (Command) -> Unit,
  modifier: Modifier = Modifier,
  topInset: Dp = 0.dp,
  wallClock: () -> Long = System::currentTimeMillis,
) {
  val foreground = Color(opaque(theme.foreground))
  val type = LocalInterfaceText.current
  val text = type.style(type.type.body, foreground)
  val heading = type.style(type.type.small, foreground.copy(alpha = 0.7f), FontWeight.SemiBold)
  val groupName = type.style(type.type.small, foreground.copy(alpha = 0.5f))
  val spin = rememberSpinSteps(running = model.anyWorking)
  val now = remember { mutableLongStateOf(wallClock()) }
  val sinces = remember(model.agents, model.lines) {
    model.agents.mapNotNull { (it as? AgentLine.Agent)?.idleSince } + model.lines.mapNotNull { (it as? SidebarLine.Agent)?.line?.idleSince }
  }
  LaunchedEffect(sinces) {
    while (true) {
      now.longValue = wallClock()
      delay(untilAgeChanges(sinces, now.longValue) ?: break)
    }
  }
  Column(modifier.background(Color(opaque(theme.chrome))).padding(top = topInset)) {
    when (model.layout) {
      SidebarLayout.SPLIT -> {
        Column(Modifier.weight(1f).fillMaxWidth()) {
          WorkspacesHeading(heading, text, onCommand)
          LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = Spacing.xs)) {
            items(model.workspaces, key = { it.id.value }) { workspace -> WorkspaceRowView(workspace, text, foreground, onCommand) }
          }
        }
        Column(Modifier.weight(1f).fillMaxWidth()) {
          Box(Modifier.fillMaxWidth().padding(horizontal = Spacing.m).height(1.dp).background(foreground.copy(alpha = 0.12f)))
          BasicText("Agents", style = heading, modifier = Modifier.padding(start = Spacing.l, top = Spacing.l, bottom = Spacing.xs))
          LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(bottom = Spacing.s)) {
            items(model.agents, key = { it.key }) { line -> AgentLineView(line, theme, text, groupName, spin, now, onCommand) }
          }
        }
      }

      SidebarLayout.NESTED -> {
        WorkspacesHeading(heading, text, onCommand)
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(top = Spacing.xs, bottom = Spacing.s)) {
          items(model.lines, key = { it.key }) { line ->
            when (line) {
              // Bold rather than filled: the fill would run into the fill of the shown agent's line right below it.
              is SidebarLine.Workspace -> WorkspaceRowView(line.row, if (line.row.active) text.copy(fontWeight = FontWeight.SemiBold) else text, foreground, onCommand, filled = false)
              is SidebarLine.Agent -> AgentLineView(line.line, theme, text, groupName, spin, now, onCommand, indent = NESTED_AGENT_INDENT)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun WorkspacesHeading(heading: TextStyle, text: TextStyle, onCommand: (Command) -> Unit) {
  val type = LocalInterfaceText.current
  Row(
    Modifier.fillMaxWidth().padding(start = Spacing.l, end = Spacing.s, top = Spacing.m, bottom = Spacing.xs),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    BasicText("Workspaces", style = heading, modifier = Modifier.weight(1f))
    Box(
      Modifier.size(HEADER_BUTTON_SIZE).macTap { onCommand(Command.CreateWorkspace()) },
      contentAlignment = Alignment.Center,
    ) {
      BasicText("+", style = text.copy(color = text.color.copy(alpha = 0.8f), fontSize = type.type.symbol.sp))
    }
  }
}

@Composable
private fun WorkspaceRowView(workspace: WorkspaceRow, text: TextStyle, foreground: Color, onCommand: (Command) -> Unit, filled: Boolean = true) {
  ContextMenuArea(
    items = {
      listOf(
        ContextMenuItem("Rename") { onCommand(Command.StartRenameWorkspace(workspace.id)) },
        ContextMenuItem("Close") { onCommand(Command.CloseWorkspace(workspace.id)) },
      )
    },
  ) {
    Box(
      Modifier
        .fillMaxWidth()
        .padding(horizontal = Spacing.xs)
        .highlighted(filled && workspace.active, foreground)
        .runs(Command.SelectWorkspace(workspace.id), onCommand)
        .padding(horizontal = Spacing.m, vertical = Spacing.s),
    ) {
      if (workspace.renaming) {
        WorkspaceNameField(workspace, text, onCommand)
      } else {
        BasicText(workspace.name, style = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

@Composable
private fun WorkspaceNameField(row: WorkspaceRow, style: TextStyle, onCommand: (Command) -> Unit) {
  val field = remember { TextFieldState(row.name, TextRange(0, row.name.length)) }
  val focusRequester = remember { FocusRequester() }
  var focused by remember { mutableStateOf(false) }
  // Only the first end counts: leaving the composition takes the focus away, which would otherwise rename after Escape.
  var ended by remember { mutableStateOf(false) }
  fun end(command: Command) {
    if (ended) return
    ended = true
    onCommand(command)
  }
  LaunchedEffect(Unit) { focusRequester.requestFocus() }
  // A field that never had the focus, such as one scrolled out of the list, gets no focus change, and the terminal would stay without the focus.
  DisposableEffect(Unit) { onDispose { end(Command.RenameWorkspace(row.id, field.text.toString())) } }
  BasicTextField(
    field,
    lineLimits = TextFieldLineLimits.SingleLine,
    textStyle = style,
    cursorBrush = SolidColor(style.color),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("workspace-name-field")
      .focusRequester(focusRequester)
      .onFocusChanged {
        if (focused && !it.isFocused) end(Command.RenameWorkspace(row.id, field.text.toString()))
        focused = it.isFocused
      }
      .onPreviewKeyEvent { event ->
        val chord = event.chord() ?: return@onPreviewKeyEvent false
        when (renameKey(chord, composing = field.composition != null)) {
          RenameKey.COMMIT -> end(Command.RenameWorkspace(row.id, field.text.toString()))
          RenameKey.CANCEL -> end(Command.CancelRenameWorkspace)
          RenameKey.TO_FIELD -> return@onPreviewKeyEvent false
        }
        true
      },
  )
}

@Composable
private fun AgentLineView(
  line: AgentLine,
  theme: Theme,
  text: TextStyle,
  groupName: TextStyle,
  spin: IntState,
  now: LongState,
  onCommand: (Command) -> Unit,
  indent: Dp = 0.dp,
) {
  val row = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs)
  when (line) {
    is AgentLine.Group -> BasicText(
      line.name,
      style = groupName,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = row.runs(line.select, onCommand).padding(start = Spacing.m, end = Spacing.m, top = Spacing.s, bottom = Spacing.xs),
    )

    is AgentLine.Agent -> if (line.menu.isEmpty()) {
      AgentRowView(line, row, theme, text, groupName, spin, now, onCommand, indent)
    } else {
      ContextMenuArea(items = { line.menu.map { ContextMenuItem(it.label) { onCommand(it.command) } } }) {
        AgentRowView(line, row, theme, text, groupName, spin, now, onCommand, indent)
      }
    }
  }
}

@Composable
private fun AgentRowView(
  line: AgentLine.Agent,
  row: Modifier,
  theme: Theme,
  text: TextStyle,
  groupName: TextStyle,
  spin: IntState,
  now: LongState,
  onCommand: (Command) -> Unit,
  indent: Dp,
) {
  Row(
    row.highlighted(line.shown, text.color, agentShape(line)).runs(line.select, onCommand).padding(start = Spacing.m + indent + AGENT_INDENT * line.depth, end = Spacing.m, top = Spacing.s, bottom = Spacing.s),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    AgentIconView(line.app, Modifier.padding(end = Spacing.s))
    Column(Modifier.weight(1f)) {
      BasicText(line.name, style = if (line.shown) text else text.copy(color = groupName.color), maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (line.message.isNotEmpty()) {
        BasicText(
          line.message,
          style = text.copy(color = text.color.copy(alpha = if (line.shown) 0.6f else 0.35f), fontSize = LocalInterfaceText.current.type.note.sp),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    line.idleSince?.let { AgentAgeText(it, now, text.copy(color = text.color.copy(alpha = 0.5f), fontSize = LocalInterfaceText.current.type.note.sp)) }
    val mark = Color(opaque(markColor(line.mark, theme)))
    // One slot for every mark, so that the name and the age do not shift when an agent starts or stops working.
    Box(Modifier.padding(start = Spacing.s).size(MARK_SLOT_SIZE).testTag("agent-mark"), contentAlignment = Alignment.Center) {
      when (line.mark) {
        AgentMark.IDLE -> Unit

        AgentMark.WORKING -> {
          val track = Color(opaque(theme.agentMarks.idle)).copy(alpha = 0.5f)
          SpinnerRing(spin, mark, track, strokeRatio = 0.22f, Modifier.fillMaxSize().testTag("agent-mark-ring"))
        }

        // A circle rather than the ● glyph: the glyph sits on the text baseline and is off center.
        else -> Canvas(Modifier.size(MARK_DOT_SIZE).testTag("agent-mark-dot")) { drawCircle(mark) }
      }
    }
  }
}

// A composable of its own rather than inline in the line: reading now there would recompose the whole line at every new minute.
@Composable
private fun AgentAgeText(since: Long, now: LongState, style: TextStyle) {
  val age = agentAge(since, now.longValue)
  if (age.isNotEmpty()) BasicText(age, style = style, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = Spacing.s).testTag("agent-age"))
}

private fun markColor(mark: AgentMark, theme: Theme): Int = when (mark) {
  AgentMark.BLOCKED -> theme.agentMarks.blocked
  AgentMark.ERROR_UNREAD -> theme.agentMarks.error
  AgentMark.IDLE_UNREAD -> theme.agentMarks.unread
  AgentMark.WORKING -> theme.agentMarks.working
  AgentMark.IDLE -> theme.agentMarks.idle
}

private fun Modifier.runs(command: Command, onCommand: (Command) -> Unit): Modifier =
  macTap { onCommand(command) }

private fun Modifier.highlighted(on: Boolean, foreground: Color, shape: Shape = Corners.controlShape): Modifier =
  background(if (on) foreground.copy(alpha = 0.14f) else Color.Transparent, shape)

private fun agentShape(line: AgentLine.Agent): Shape {
  val top = if (line.joinsAbove) 0.dp else Corners.control
  val bottom = if (line.joinsBelow) 0.dp else Corners.control
  return RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
}
