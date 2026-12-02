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
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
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
import io.github.mataku.nikol.control.Presence
import io.github.mataku.nikol.control.RoleEntry
import io.github.mataku.nikol.control.RoleTemplates
import io.github.mataku.nikol.control.SetCopy
import io.github.mataku.nikol.control.TemplateFile
import io.github.mataku.nikol.delegation.ROLE_EXTENSION
import kotlinx.coroutines.Job
import io.github.mataku.nikol.delegation.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.delegation.RoleFields
import io.github.mataku.nikol.delegation.fields
import io.github.mataku.nikol.terminal.visibleText
import io.github.mataku.nikol.ui.mac.Alert
import io.github.mataku.nikol.ui.mac.AlertQuestion
import io.github.mataku.nikol.ui.mac.ChoicePicker
import io.github.mataku.nikol.ui.mac.ControlShape
import io.github.mataku.nikol.ui.mac.LocalMacColors
import io.github.mataku.nikol.ui.mac.MacPushButton
import io.github.mataku.nikol.ui.mac.GroupDivider
import io.github.mataku.nikol.ui.mac.SettingsGroup
import io.github.mataku.nikol.ui.mac.Sheet
import io.github.mataku.nikol.delegation.RoleDraft

/** The role files as the settings change them; each call reads or writes the files, and a non-null answer says what went wrong. */
interface RoleEditor {
  fun entries(): List<RoleEntry>

  /** [change] is applied to the fields as the file has them when it is written, so that a field edited elsewhere since is kept. */
  fun save(name: String, change: (RoleFields) -> RoleFields): String?

  fun create(name: String): String?

  fun delete(name: String): String?

  /** Shows the role's file in the Finder, for the user to open the instructions in an editor of their own choosing; null when it did. */
  fun reveal(name: String): String?

  /** Writes the bundled templates to nikol's own folder and shows it in the Finder; null when it did. */
  fun showTemplates(): String?

  fun templateFiles(set: String): List<TemplateFile>

  /** Only for the user's click on Add in the template set sheet. */
  fun copySet(set: String): SetCopy
}

/** The template set sheet: the set chosen and its files as the roles folder has them. */
data class TemplateSetDraft(val set: String, val files: List<TemplateFile>)

/**
 * The roles the settings show, the changes made to them, and the role open in the sheet. Kept above the panes in [scope], the settings
 * window's, so that switching panes neither reads the files again nor cancels a change before its problem is shown. The files are read off
 * the UI thread, as the fonts and themes are: a dotfiles link may reach a slow disk, and the folder may hold many roles. They are read when
 * the settings open and after each change made here; a file edited elsewhere shows after the settings open again.
 */
class RoleList(private val editor: RoleEditor, private val scope: CoroutineScope, private val io: CoroutineDispatcher = Dispatchers.IO) {
  private val mutableEntries = MutableStateFlow<List<RoleEntry>>(emptyList())
  private val mutableProblem = MutableStateFlow<String?>(null)
  private val mutableDraft = MutableStateFlow<RoleDraft?>(null)
  private val mutableDraftProblem = MutableStateFlow<String?>(null)
  val entries: StateFlow<List<RoleEntry>> = mutableEntries
  val problem: StateFlow<String?> = mutableProblem
  val draft: StateFlow<RoleDraft?> = mutableDraft
  val draftProblem: StateFlow<String?> = mutableDraftProblem
  private val mutableTemplateSet = MutableStateFlow<TemplateSetDraft?>(null)
  val templateSet: StateFlow<TemplateSetDraft?> = mutableTemplateSet

  // One change at a time: two saves at once would each read the file before the other wrote it, and the later write would undo the first.
  private val writes = Mutex()

  init {
    scope.launch { mutableEntries.value = withContext(io) { editor.entries() } }
  }

  fun change(action: (RoleEditor) -> String?) {
    scope.launch {
      val (answer, read) = writes.withLock { withContext(io) { action(editor).let { it to editor.entries() } } }
      mutableProblem.value = answer
      mutableEntries.value = read
    }
  }

  fun open(draft: RoleDraft) {
    mutableDraftProblem.value = null
    mutableDraft.value = draft
  }

  fun update(change: (RoleDraft) -> RoleDraft) {
    mutableDraft.update { draft -> draft?.let(change) }
  }

  fun cancel() {
    mutableDraft.value = null
  }

  // Touched only on the UI thread, which runs both save and the coroutine's end.
  private var saving = false

  /** Saves the sheet's role and closes the sheet, or keeps it open with the reason it could not; a second Save while one runs is ignored. */
  fun save() {
    val draft = mutableDraft.value ?: return
    if (saving) return
    draft.problem(taken = mutableEntries.value.filter { it.role != null || it.problem != null }.mapTo(HashSet()) { it.name })?.let {
      mutableDraftProblem.value = it
      return
    }
    saving = true
    scope.launch {
      try {
        val (made, saved, read) = writes.withLock {
          withContext(io) {
            val made = if (draft.isNew) editor.create(draft.name) else null
            val saved = if (made == null) editor.save(draft.name, draft::change) else null
            Triple(made, saved, editor.entries())
          }
        }
        mutableEntries.value = read
        when {
          made != null -> mutableDraftProblem.value = made
          saved != null -> {
            // The file exists now, so a second Save edits it rather than failing to make it again; nothing in it is kept from the sheet.
            if (draft.isNew) mutableDraft.value = RoleDraft(draft.name, isNew = false, RoleFields(), draft.fields)
            mutableDraftProblem.value = saved
          }
          else -> mutableDraft.value = null
        }
      } finally {
        saving = false
      }
    }
  }

  fun reveal(name: String) {
    scope.launch { withContext(io) { editor.reveal(name) }?.let { mutableProblem.value = it } }
  }

  fun showTemplates() {
    scope.launch { mutableProblem.value = withContext(io) { editor.showTemplates() } }
  }

  // Kept so that a read still running when the sheet is cancelled or another set is chosen cannot open the sheet again or show the wrong set.
  private var templateRead: Job? = null

  fun openTemplateSet() = chooseTemplateSet(RoleTemplates.SETS.first())

  fun chooseTemplateSet(set: String) {
    if (copying) return
    templateRead?.cancel()
    templateRead = scope.launch {
      val files = withContext(io) { editor.templateFiles(set) }
      mutableTemplateSet.value = TemplateSetDraft(set, files)
    }
  }

  fun cancelTemplateSet() {
    templateRead?.cancel()
    mutableTemplateSet.value = null
  }

  // Touched only on the UI thread, as saving is.
  private var copying = false

  /** Copies the sheet's set and closes the sheet; the files kept, or why it stopped, show under the roles. A second Add while one runs is ignored. */
  fun addTemplateSet() {
    val draft = mutableTemplateSet.value ?: return
    if (copying) return
    copying = true
    templateRead?.cancel()
    scope.launch {
      try {
        val (copy, read) = writes.withLock { withContext(io) { editor.copySet(draft.set) to editor.entries() } }
        mutableEntries.value = read
        mutableProblem.value = copy.problem ?: keptMessage(copy.kept)
        mutableTemplateSet.value = null
      } finally {
        copying = false
      }
    }
  }
}

internal fun keptMessage(kept: List<String>): String? {
  if (kept.isEmpty()) return null
  val files = kept.map { "$it$ROLE_EXTENSION" }
  val named = if (files.size == 1) files.single() else files.dropLast(1).joinToString(", ") + " and " + files.last()
  return "Kept $named, which ${if (files.size == 1) "was" else "were"} already there"
}

fun deleteRoleQuestion(name: String): AlertQuestion =
  AlertQuestion("Delete $name.md?", "The role's file is removed from the roles folder. A link is removed, not the file it points to.", "Delete", destructive = true)

private fun summary(fields: RoleFields): String = listOfNotNull(fields.agent ?: "the caller's agent", fields.model, fields.effort).joinToString(" · ") { visibleText(it) }

/** The entry's own role, orchestrator.md, apart from the workers' since it is the agent the user talks to. */
@Composable
internal fun OrchestratorGroup(roles: RoleList) {
  val colors = LocalMacColors.current
  val label = TextStyle(color = colors.text, fontSize = 13.sp)
  val note = TextStyle(color = colors.mutedText, fontSize = 12.sp)
  val entries by roles.entries.collectAsState()
  val entry = entries.firstOrNull { it.name == ORCHESTRATOR_ROLE } ?: return
  SettingsGroup {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        BasicText("orchestrator.md", style = label.copy(fontWeight = FontWeight.SemiBold))
        val role = entry.role
        BasicText(
          when {
            entry.problem != null -> "orchestrator.md ${entry.problem}"
            role == null -> "No file yet: Orchestrate with Agents starts Claude Code with nikol's agent guide alone"
            else -> listOfNotNull(role.agent ?: "claude", role.model, role.effort).joinToString(" · ") { visibleText(it) }
          },
          style = if (entry.problem != null) note.copy(color = colors.warning) else note,
        )
      }
      val role = entry.role
      when {
        role == null && entry.problem == null -> MacPushButton("Create", { roles.change { it.create(ORCHESTRATOR_ROLE) } }, Modifier.testTag("role-create-orchestrator"))
        role != null -> MacPushButton("Edit…", { roles.open(RoleDraft.edit(ORCHESTRATOR_ROLE, role.fields)) }, Modifier.testTag("role-edit-orchestrator"))
        else -> MacPushButton("Show in Finder", { roles.reveal(ORCHESTRATOR_ROLE) }, Modifier.testTag("role-reveal-orchestrator"))
      }
    }
  }
}

/** The workers' roles as a list, one line each, with the sheet for the fields. */
@Composable
internal fun WorkerRoleGroup(roles: RoleList, onRevealRoles: () -> Unit) {
  val colors = LocalMacColors.current
  val label = TextStyle(color = colors.text, fontSize = 13.sp)
  val note = TextStyle(color = colors.mutedText, fontSize = 12.sp)
  val entries by roles.entries.collectAsState()
  val problem by roles.problem.collectAsState()
  var confirming by remember(roles) { mutableStateOf<String?>(null) }
  val workers = entries.filter { it.name != ORCHESTRATOR_ROLE }
  problem?.let { BasicText(it, style = note.copy(color = colors.warning), modifier = Modifier.testTag("role-problem")) }
  SettingsGroup {
    if (workers.isEmpty()) BasicText("No roles yet. Roles are optional: without them every worker runs on the entry's agent with only the task it is given. Add one, or add a template set.", style = note)
    workers.forEachIndexed { index, entry ->
      if (index > 0) GroupDivider()
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
          Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            BasicText(entry.name, style = label.copy(fontWeight = FontWeight.SemiBold))
            entry.role?.let { BasicText(summary(it.fields), style = note) }
          }
          val description = entry.problem?.let { "${entry.name}.md $it" } ?: entry.role?.description
          if (description != null) {
            BasicText(visibleText(description), style = if (entry.problem != null) note.copy(color = colors.warning) else note, maxLines = 2)
          }
        }
        val role = entry.role
        if (role != null) {
          MacPushButton("Edit…", { roles.open(RoleDraft.edit(entry.name, role.fields)) }, Modifier.testTag("role-edit-${entry.name}"))
        } else {
          MacPushButton("Show in Finder", { roles.reveal(entry.name) }, Modifier.testTag("role-reveal-${entry.name}"))
        }
        MacPushButton("−", { confirming = entry.name }, Modifier.testTag("role-remove-${entry.name}"))
      }
    }
  }
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
    MacPushButton("+", { roles.open(RoleDraft.new()) }, Modifier.testTag("role-add"))
    MacPushButton("Add Template Set…", roles::openTemplateSet, Modifier.testTag("role-add-set"))
    MacPushButton("Show Templates", roles::showTemplates, Modifier.testTag("role-templates"))
    Box(Modifier.weight(1f))
    MacPushButton("Show in Finder", onRevealRoles, Modifier.testTag("reveal-roles"))
  }
  BasicText("A role's text goes before the task in a worker's prompt. Do not forbid writing files there: the worker writes its report to one.", style = note)
  confirming?.let { name ->
    Alert(
      name,
      deleteRoleQuestion(name),
      onConfirm = {
        confirming = null
        roles.change { it.delete(name) }
      },
      onCancel = { confirming = null },
    )
  }
}

/** The sheet that adds a role or edits one's fields; the text below the frontmatter is edited in the user's own editor, found through Show in Finder. */
@Composable
internal fun RoleSheet(roles: RoleList, agents: List<String>) {
  val draft by roles.draft.collectAsState()
  val problem by roles.draftProblem.collectAsState()
  val current = draft ?: return
  val colors = LocalMacColors.current
  val note = TextStyle(color = colors.mutedText, fontSize = 12.sp)
  val isOrchestrator = current.name == ORCHESTRATOR_ROLE
  val title = when {
    current.isNew -> "New Role"
    isOrchestrator -> "orchestrator.md"
    else -> "${current.name}.md"
  }
  Sheet(title, onCancel = roles::cancel, tag = "role-sheet") {
    if (current.isNew) {
      SheetRow("Name") {
        CommitField(current.name, "sheet-name", null, placeholder = "review", onChange = { roles.update { d -> d.copy(name = it.trim()) } }) {}
      }
    }
    SheetRow("Agent") {
      val shown = (listOf<String?>(null) + agents + listOfNotNull(current.fields.agent?.takeIf { it !in agents })).distinct()
      ChoicePicker(
        current.fields.agent,
        shown,
        { agent ->
          when {
            agent == null -> if (isOrchestrator) "claude (default)" else "The caller's agent"
            agent !in agents -> "${visibleText(agent)} (not in agents)"
            else -> agent
          }
        },
        "sheet-agent",
        { roles.update { d -> d.copy(fields = d.fields.copy(agent = it)) } },
        width = 240.dp,
      )
    }
    SheetRow("Model") {
      CommitField(current.fields.model.orEmpty(), "sheet-model", null, placeholder = "the agent's default", onChange = { roles.update { d -> d.copy(fields = d.fields.copy(model = it)) } }) {}
    }
    SheetRow("Effort") {
      CommitField(current.fields.effort.orEmpty(), "sheet-effort", null, placeholder = "the agent's default", onChange = { roles.update { d -> d.copy(fields = d.fields.copy(effort = it)) } }) {}
    }
    if (!isOrchestrator) {
      SheetRow("Description") {
        CommitField(current.fields.description.orEmpty(), "sheet-description", null, placeholder = "What the role is for", onChange = { roles.update { d -> d.copy(fields = d.fields.copy(description = it)) } }) {}
      }
    }
    BasicText(
      if (isOrchestrator) "Its text goes into the system prompt of the agent you talk to." else "The entry agent picks a role by its description.",
      style = note,
    )
    problem?.let { BasicText(it, style = note.copy(color = colors.warning), modifier = Modifier.testTag("sheet-problem")) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
      if (!current.isNew) MacPushButton("Show in Finder", { roles.reveal(current.name) }, Modifier.testTag("sheet-reveal"))
      Box(Modifier.weight(1f))
      MacPushButton("Cancel", roles::cancel, Modifier.testTag("sheet-cancel"))
      MacPushButton("Save", roles::save, Modifier.testTag("sheet-save"))
    }
  }
}

/** The sheet that copies a template set into the roles folder, which only the user's click on Add does. */
@Composable
internal fun TemplateSetSheet(roles: RoleList) {
  val draft by roles.templateSet.collectAsState()
  val current = draft ?: return
  val colors = LocalMacColors.current
  val label = TextStyle(color = colors.text, fontSize = 13.sp)
  val note = TextStyle(color = colors.mutedText, fontSize = 12.sp)
  Sheet("Add Template Set", onCancel = roles::cancelTemplateSet, tag = "template-sheet") {
    SheetRow("Set") {
      ChoicePicker(current.set, RoleTemplates.SETS, { it }, "template-set", roles::chooseTemplateSet, width = 240.dp)
    }
    BasicText(RoleTemplates.summary(current.set), style = note)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
      current.files.forEach { file ->
        val state = when (file.presence) {
          Presence.MISSING -> file.description?.let { visibleText(it) }.orEmpty()
          Presence.PRESENT -> "already there, kept"
          Presence.EMPTY -> "already there and empty, kept: delete it first to add the template's"
        }
        BasicText(
          "${file.name}$ROLE_EXTENSION: $state",
          style = if (file.presence == Presence.MISSING) label else note,
          maxLines = 2,
          modifier = Modifier.testTag("template-file-${file.name}"),
        )
      }
    }
    val adds = current.files.any { it.presence == Presence.MISSING }
    BasicText(
      if (adds) {
        "Their text goes into the agents' prompts: orchestrator.md into the entry's, the others into each worker's. A file already in the roles folder is never replaced."
      } else {
        "Every file of this set is already in the roles folder."
      },
      style = note,
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
      MacPushButton("Show Templates", roles::showTemplates, Modifier.testTag("template-show"))
      Box(Modifier.weight(1f))
      MacPushButton("Cancel", roles::cancelTemplateSet, Modifier.testTag("template-cancel"))
      if (adds) MacPushButton("Add", roles::addTemplateSet, Modifier.testTag("template-add"))
    }
  }
}

@Composable
private fun SheetRow(label: String, field: @Composable () -> Unit) {
  val colors = LocalMacColors.current
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
    BasicText(label, style = TextStyle(color = colors.text, fontSize = 13.sp), modifier = Modifier.width(SHEET_LABEL_WIDTH))
    Box(Modifier.weight(1f)) { field() }
  }
}

private val SHEET_LABEL_WIDTH = 88.dp

private val WithoutLineBreaks = InputTransformation {
  val text = asCharSequence()
  for (i in text.indices.reversed()) if (text[i] == '\n') replace(i, i + 1, "")
}

// Committed on Return or when the focus leaves, rather than on each key, so that a half-typed model is never written to the file.
@Composable
private fun CommitField(value: String, tag: String, width: Dp?, placeholder: String = "", onChange: (String) -> Unit = {}, onCommit: (String) -> Unit) {
  val colors = LocalMacColors.current
  val text = TextStyle(color = colors.text, fontSize = 13.sp)
  val field = remember { TextFieldState(value) }
  val empty by remember { derivedStateOf { field.text.isEmpty() } }
  var focused by remember { mutableStateOf(false) }
  val change by rememberUpdatedState(onChange)
  LaunchedEffect(value) {
    // Replaced only when it differs, since replacing the text moves the cursor to its end.
    if (field.text.toString() != value) field.setTextAndPlaceCursorAtEnd(value)
  }
  LaunchedEffect(field) {
    snapshotFlow { field.text.toString() }.drop(1).collect { change(it) }
  }
  fun commit() {
    val typed = field.text.toString()
    if (typed != value) onCommit(typed)
  }
  Box(
    (if (width == null) Modifier.fillMaxWidth() else Modifier.width(width))
      .border(0.5.dp, colors.border, ControlShape)
      .padding(horizontal = Spacing.s, vertical = Spacing.xs),
  ) {
    if (empty) BasicText(placeholder, style = text.copy(color = colors.mutedText))
    BasicTextField(
      field,
      inputTransformation = WithoutLineBreaks,
      lineLimits = TextFieldLineLimits.SingleLine,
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
