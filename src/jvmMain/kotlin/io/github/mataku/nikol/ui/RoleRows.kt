package io.github.mataku.nikol.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.control.RoleEntry
import io.github.mataku.nikol.run.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.run.RoleFields
import io.github.mataku.nikol.run.fields
import io.github.mataku.nikol.terminal.visibleText
import io.github.mataku.nikol.ui.mac.ChoicePicker
import io.github.mataku.nikol.ui.mac.ControlShape
import io.github.mataku.nikol.ui.mac.LocalMacColors
import io.github.mataku.nikol.ui.mac.MacPushButton

/** The role files as the settings change them; each call reads or writes the files, and a non-null answer says what went wrong. */
interface RoleEditor {
  fun entries(): List<RoleEntry>

  /** [change] is applied to the fields as the file has them when it is written, so that a field edited elsewhere since is kept. */
  fun save(name: String, change: (RoleFields) -> RoleFields): String?

  fun create(name: String): String?

  fun delete(name: String): String?

  /** Opens the role's file in the app the user has for it, for the instructions. */
  fun edit(name: String)

  /** Writes the bundled templates to nikol's own folder and shows it in the Finder; null when it did. */
  fun showTemplates(): String?
}

// Off the UI thread, as the fonts and themes are: a dotfiles link may reach a slow disk, and the folder may hold many roles.
// Read when the section first shows and again after each change made here; a file edited elsewhere shows after the settings open again.
@Composable
internal fun RoleRows(editor: RoleEditor, agents: List<String>) {
  val colors = LocalMacColors.current
  val label = TextStyle(color = colors.text, fontSize = 13.sp)
  val note = TextStyle(color = colors.mutedText, fontSize = 12.sp)
  var entries by remember(editor) { mutableStateOf<List<RoleEntry>>(emptyList()) }
  var problem by remember(editor) { mutableStateOf<String?>(null) }
  var confirming by remember(editor) { mutableStateOf<String?>(null) }
  val scope = rememberCoroutineScope()
  LaunchedEffect(editor) { entries = withContext(Dispatchers.IO) { editor.entries() } }
  val writes = remember(editor) { Mutex() }
  // One change at a time: two saves at once would each read the file before the other wrote it, and the later write would undo the first.
  fun act(action: () -> String?, done: (String?) -> Unit = {}) {
    scope.launch {
      val (answer, read) = writes.withLock { withContext(Dispatchers.IO) { action().let { it to editor.entries() } } }
      problem = answer
      entries = read
      done(answer)
    }
  }
  Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
    BasicText("Roles", style = label)
    BasicText(
      "A role's text goes before the task in the worker's prompt. Do not tell a worker to write no files there: it writes its report to one.",
      style = note,
    )
    problem?.let { BasicText(it, style = note.copy(color = colors.warning), modifier = Modifier.testTag("role-problem")) }
    for (entry in entries) {
      RoleBlock(entry, agents, confirming == entry.name, label, note, onSave = { change -> act({ editor.save(entry.name, change) }) },
        onEdit = { scope.launch(Dispatchers.IO) { editor.edit(entry.name) } },
        onCreate = { act({ editor.create(entry.name) }) }, onAskDelete = { confirming = entry.name }, onCancelDelete = { confirming = null },
        onDelete = {
          confirming = null
          act({ editor.delete(entry.name) })
        })
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
      BasicText(
        "Templates for orchestrator.md and two workers: copy one into the roles folder and edit it. Set a model and an effort here, after copying.",
        style = note,
        modifier = Modifier.weight(1f),
      )
      MacPushButton("Show Templates", {
        scope.launch {
          problem = withContext(Dispatchers.IO) { editor.showTemplates() }
        }
      }, Modifier.testTag("role-templates"))
    }
    var name by remember(editor) { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
      CommitField(name, "role-new-name", 200.dp, placeholder = "new-role-name", onChange = { name = it.trim() }) {}
      MacPushButton("+ Add Role", {
        val typed = name
        act({ editor.create(typed) }) { if (it == null && name == typed) name = "" }
      }, Modifier.testTag("role-add"))
    }
  }
}

@Composable
private fun RoleBlock(
  entry: RoleEntry,
  agents: List<String>,
  confirming: Boolean,
  label: TextStyle,
  note: TextStyle,
  onSave: ((RoleFields) -> RoleFields) -> Unit,
  onEdit: () -> Unit,
  onCreate: () -> Unit,
  onAskDelete: () -> Unit,
  onCancelDelete: () -> Unit,
  onDelete: () -> Unit,
) {
  val colors = LocalMacColors.current
  val isOrchestrator = entry.name == ORCHESTRATOR_ROLE
  val role = entry.role
  Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
      BasicText(if (isOrchestrator) "orchestrator (Orchestrate with Agents)" else entry.name, style = label.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
      when {
        confirming -> {
          BasicText("Delete ${entry.name}.md?", style = note)
          MacPushButton("Cancel", onCancelDelete, Modifier.testTag("role-cancel-${entry.name}"))
          MacPushButton("Delete", onDelete, Modifier.testTag("role-delete-${entry.name}"))
        }
        role == null && entry.problem == null -> MacPushButton("Create", onCreate, Modifier.testTag("role-create-${entry.name}"))
        else -> {
          MacPushButton("Edit…", onEdit, Modifier.testTag("role-edit-${entry.name}"))
          MacPushButton("−", onAskDelete, Modifier.testTag("role-remove-${entry.name}"))
        }
      }
    }
    when {
      entry.problem != null -> BasicText("${entry.name}.md ${entry.problem}", style = note.copy(color = colors.warning))
      role == null -> BasicText("No orchestrator.md: Orchestrate with Agents starts Claude Code with nikol's agent guide alone.", style = note)
      else -> {
        val fields = role.fields
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
          val shownAgents = (listOf<String?>(null) + agents + listOfNotNull(fields.agent?.takeIf { it !in agents })).distinct()
          ChoicePicker(
            fields.agent,
            shownAgents,
            { agent ->
              when {
                agent == null -> if (isOrchestrator) "claude (default)" else "The caller's agent"
                agent !in agents -> "${visibleText(agent)} (not in agents)"
                else -> agent
              }
            },
            "role-agent-${entry.name}",
            { agent -> onSave { it.copy(agent = agent) } },
          )
          BasicText("Model", style = note)
          CommitField(fields.model.orEmpty(), "role-model-${entry.name}", 120.dp) { model -> onSave { it.copy(model = model.ifBlank { null }) } }
          BasicText("Effort", style = note)
          CommitField(fields.effort.orEmpty(), "role-effort-${entry.name}", 80.dp) { effort -> onSave { it.copy(effort = effort.ifBlank { null }) } }
        }
        if (!isOrchestrator) {
          CommitField(fields.description.orEmpty(), "role-description-${entry.name}", null, placeholder = "What the role is for, shown to the agent") {
            description -> onSave { it.copy(description = description.ifBlank { null }) }
          }
        }
      }
    }
  }
}

// Committed on Return or when the focus leaves, rather than on each key, so that a half-typed model is never written to the file.
@Composable
private fun CommitField(value: String, tag: String, width: Dp?, placeholder: String = "", onChange: (String) -> Unit = {}, onCommit: (String) -> Unit) {
  val colors = LocalMacColors.current
  val text = TextStyle(color = colors.text, fontSize = 13.sp)
  var typed by remember(value) { mutableStateOf(value) }
  var focused by remember { mutableStateOf(false) }
  fun commit() {
    if (typed != value) onCommit(typed)
  }
  Box(
    (if (width == null) Modifier.fillMaxWidth() else Modifier.width(width))
      .border(0.5.dp, colors.border, ControlShape)
      .padding(horizontal = Spacing.s, vertical = Spacing.xs),
  ) {
    if (typed.isEmpty()) BasicText(placeholder, style = text.copy(color = colors.mutedText))
    BasicTextField(
      typed,
      {
        typed = it.replace("\n", "")
        onChange(typed)
      },
      singleLine = true,
      textStyle = text,
      cursorBrush = SolidColor(colors.text),
      modifier = Modifier
        .fillMaxWidth()
        .testTag(tag)
        .onFocusChanged {
          if (focused && !it.isFocused) commit()
          focused = it.isFocused
        }
        .onPreviewKeyEvent {
          if (it.type == KeyEventType.KeyDown && it.key == Key.Enter) {
            commit()
            true
          } else {
            false
          }
        },
    )
  }
}
