package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import io.github.mataku.nikol.ui.core.Spacing
import kotlinx.coroutines.flow.update
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.app.control.Presence
import io.github.mataku.nikol.app.control.RoleEntry
import io.github.mataku.nikol.app.control.RoleTemplates
import io.github.mataku.nikol.app.delegation.ROLE_EXTENSION
import io.github.mataku.nikol.app.delegation.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.app.delegation.PROJECT_ROLE
import io.github.mataku.nikol.app.delegation.RoleFields
import io.github.mataku.nikol.app.delegation.isWorkerRoleName
import io.github.mataku.nikol.app.delegation.fields
import io.github.mataku.nikol.lens.core.visibleText
import io.github.mataku.nikol.ui.core.mac.Alert
import io.github.mataku.nikol.ui.core.mac.AlertQuestion
import io.github.mataku.nikol.ui.core.mac.ChoicePicker
import io.github.mataku.nikol.ui.core.mac.FormButton
import io.github.mataku.nikol.ui.core.mac.FormButtons
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MacPushButton
import io.github.mataku.nikol.ui.core.mac.GroupDivider
import io.github.mataku.nikol.ui.core.mac.SettingsGroup
import io.github.mataku.nikol.ui.core.mac.Sheet
import io.github.mataku.nikol.ui.core.mac.MacTextField
import io.github.mataku.nikol.app.delegation.RoleDraft
import io.github.mataku.nikol.app.control.RoleList

fun deleteRoleQuestion(name: String): AlertQuestion =
  AlertQuestion("Delete $name.md?", "The role's file is removed from the roles folder. A link is removed, not the file it points to.", "Delete", destructive = true)

private fun summary(fields: RoleFields): String = listOfNotNull(fields.agent ?: "the caller's agent", fields.model, fields.effort).joinToString(" · ") { visibleText(it) }

/** The roles of the agents the user talks to, orchestrator.md and project.md, apart from the workers'. */
@Composable
internal fun OrchestratorGroup(roles: RoleList) {
  val entries by roles.entries.collectAsState()
  val own = entries.filter { !isWorkerRoleName(it.name) }
  if (own.isEmpty()) return
  SettingsGroup {
    own.forEachIndexed { index, entry ->
      if (index > 0) GroupDivider()
      EntryRoleRow(entry, if (entry.name == PROJECT_ROLE) NO_PROJECT_ROLE else NO_ORCHESTRATOR_ROLE, roles)
    }
  }
}

private const val NO_ORCHESTRATOR_ROLE = "No file yet: Orchestrate with Agents starts Claude Code with Nikol's agent guide alone"
private const val NO_PROJECT_ROLE = "No file yet: a project's orchestrator follows orchestrator.md"

@Composable
private fun EntryRoleRow(entry: RoleEntry, missing: String, roles: RoleList) {
  val colors = LocalMacColors.current
  val label = TextStyle(color = colors.text, fontSize = 13.sp)
  val note = TextStyle(color = colors.mutedText, fontSize = 12.sp)
  val name = entry.name
  val role = entry.role
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
      BasicText("$name.md", style = label.copy(fontWeight = FontWeight.SemiBold))
      BasicText(
        when {
          entry.problem != null -> "$name.md ${entry.problem}"
          role == null -> missing
          else -> listOfNotNull(role.agent ?: "claude", role.model, role.effort).joinToString(" · ") { visibleText(it) }
        },
        style = if (entry.problem != null) note.copy(color = colors.warning) else note,
      )
    }
    when {
      role == null && entry.problem == null -> MacPushButton("Create", { roles.change { it.create(name) } }, Modifier.testTag("role-create-$name"))
      role != null -> MacPushButton("Edit…", { roles.open(RoleDraft.edit(name, role.fields)) }, Modifier.testTag("role-edit-$name"))
      else -> MacPushButton("Show in Finder", { roles.reveal(name) }, Modifier.testTag("role-reveal-$name"))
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
  val workers = entries.filter { isWorkerRoleName(it.name) }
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
  val talksToUser = !current.isNew && !isWorkerRoleName(current.name)
  val title = when {
    current.isNew -> "New Role"
    else -> "${current.name}.md"
  }
  Sheet(title, onCancel = roles::cancel, tag = "role-sheet") {
    if (current.isNew) {
      SheetRow("Name") {
        MacTextField(current.name, onValueChange = { roles.update { d -> d.copy(name = it.trim()) } }, tag = "sheet-name", modifier = Modifier.fillMaxWidth(), placeholder = "review")
      }
    }
    SheetRow("Agent") {
      val shown = (listOf<String?>(null) + agents + listOfNotNull(current.fields.agent?.takeIf { it !in agents })).distinct()
      ChoicePicker(
        current.fields.agent,
        shown,
        { agent ->
          when {
            agent == null -> if (talksToUser) "claude (default)" else "The caller's agent"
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
      MacTextField(current.fields.model.orEmpty(), onValueChange = { roles.update { d -> d.copy(fields = d.fields.copy(model = it)) } }, tag = "sheet-model", modifier = Modifier.fillMaxWidth(), placeholder = "the agent's default")
    }
    SheetRow("Effort") {
      MacTextField(current.fields.effort.orEmpty(), onValueChange = { roles.update { d -> d.copy(fields = d.fields.copy(effort = it)) } }, tag = "sheet-effort", modifier = Modifier.fillMaxWidth(), placeholder = "the agent's default")
    }
    if (!talksToUser) {
      SheetRow("Description") {
        MacTextField(current.fields.description.orEmpty(), onValueChange = { roles.update { d -> d.copy(fields = d.fields.copy(description = it)) } }, tag = "sheet-description", modifier = Modifier.fillMaxWidth(), placeholder = "What the role is for")
      }
    }
    BasicText(
      if (talksToUser) "Its text goes into the system prompt of the agent you talk to." else "The entry agent picks a role by its description.",
      style = note,
    )
    problem?.let { BasicText(it, style = note.copy(color = colors.warning), modifier = Modifier.testTag("sheet-problem")) }
    FormButtons(
      cancel = FormButton("Cancel", roles::cancel, "sheet-cancel"),
      primary = FormButton("Save", roles::save, "sheet-save"),
      leading = if (current.isNew) emptyList() else listOf(FormButton("Show in Finder", { roles.reveal(current.name) }, "sheet-reveal")),
    )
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
        "Their text goes into the agents' prompts: orchestrator.md into the entry's, project.md into that of a project's orchestrator, the others into each worker's. A file already in the roles folder is never replaced."
      } else {
        "Every file of this set is already in the roles folder."
      },
      style = note,
    )
    // Adding the file alone changes what projects follow, though the user's orchestrator.md is kept.
    if (current.files.any { it.name == PROJECT_ROLE && it.presence == Presence.MISSING } && current.files.any { it.name == ORCHESTRATOR_ROLE && it.presence == Presence.PRESENT }) {
      BasicText("Projects follow your orchestrator.md now. With project.md added, they follow that instead.", style = note, modifier = Modifier.testTag("template-project-note"))
    }
    FormButtons(
      cancel = FormButton("Cancel", roles::cancelTemplateSet, "template-cancel"),
      primary = if (adds) FormButton("Add", roles::addTemplateSet, "template-add") else null,
      leading = listOf(FormButton("Show Templates", roles::showTemplates, "template-show")),
    )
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
