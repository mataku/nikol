package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.app.scheduler.AGENTS
import io.github.mataku.nikol.app.scheduler.INTERVALS
import io.github.mataku.nikol.app.scheduler.QUARTERS
import io.github.mataku.nikol.app.scheduler.SchedulerModel
import io.github.mataku.nikol.app.scheduler.SchedulerTaskRow
import io.github.mataku.nikol.app.scheduler.TaskForm
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.CloseCross
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.Alert
import io.github.mataku.nikol.ui.core.mac.AlertQuestion
import io.github.mataku.nikol.ui.core.mac.ChoicePicker
import io.github.mataku.nikol.ui.core.mac.GroupDivider
import io.github.mataku.nikol.ui.core.mac.FormButton
import io.github.mataku.nikol.ui.core.mac.FormButtons
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MacCheckbox
import io.github.mataku.nikol.ui.core.mac.MacColors
import io.github.mataku.nikol.ui.core.mac.MacPushButton
import io.github.mataku.nikol.ui.core.mac.MacSegmentedControl
import io.github.mataku.nikol.ui.core.mac.MacSwitch
import io.github.mataku.nikol.ui.core.mac.MacTextArea
import io.github.mataku.nikol.ui.core.mac.MacTextField
import io.github.mataku.nikol.ui.core.mac.SettingsGroup
import io.github.mataku.nikol.ui.core.mac.macClickable
import io.github.mataku.nikol.ui.core.opaque

private val DAY_LABELS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val LABEL_WIDTH = 72.dp

/** A task being added ([base] null) or changed. */
private data class Editing(val base: String?, val form: TaskForm, val problem: String? = null, val confirmingDelete: Boolean = false)

fun deleteTaskQuestion(name: String): AlertQuestion =
  AlertQuestion("Delete $name?", "The task is removed from the task file, and its runs' tabs close.", "Delete", destructive = true)

/**
 * The scheduler's side pane: the tasks with their runs, and the form that adds or changes one. [problemOf] checks a form against the file,
 * [commandLine] gives what a run of an agent types, as the launch builds it, and [folder] gives the folder a new task starts with, asked for as the form opens.
 */
@Composable
fun SchedulerPane(
  model: SchedulerModel,
  theme: Theme,
  run: (Command) -> Unit,
  problemOf: (String?, TaskForm) -> String?,
  commandLine: (String) -> String,
  folder: () -> String,
  modifier: Modifier = Modifier,
  onClose: (() -> Unit)? = null,
) {
  val colors = remember(theme) { MacColors.from(theme) }
  var editing by remember { mutableStateOf<Editing?>(null) }
  CompositionLocalProvider(LocalMacColors provides colors) {
    Column(modifier.background(Color(opaque(theme.chrome))).testTag("scheduler-pane")) {
      val current = editing
      Row(Modifier.fillMaxWidth().height(Spacing.grid(7)).padding(horizontal = Spacing.l), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        val title = when {
          current == null -> "Scheduler"
          current.base == null -> "New Task"
          else -> current.base
        }
        BasicText(title, Modifier.weight(1f), style = TextStyle(color = colors.mutedText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (current == null && model.canEdit) MacPushButton("+", { editing = Editing(null, TaskForm(folder = folder())) }, Modifier.testTag("scheduler-add"))
        onClose?.let { close -> CloseCross(colors.mutedText, close, Modifier.testTag("scheduler-close")) }
      }
      Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = Spacing.l, end = Spacing.l, bottom = Spacing.l, top = Spacing.s),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
      ) {
        model.problems.forEach { BasicText(it, style = TextStyle(color = colors.warning, fontSize = 12.sp)) }
        if (current == null) {
          TaskList(model, run) { name -> model.row(name)?.let { editing = Editing(name, TaskForm.of(it.task)) } }
          Note("Tasks run only while Nikol is open. They are kept in ${model.path}.")
        } else {
          TaskEditor(
            current,
            commandLine(current.form.agent),
            onChange = { editing = it },
            onSave = {
              val problem = problemOf(current.base, current.form)
              if (problem != null) {
                editing = current.copy(problem = problem)
              } else {
                run(Command.SchedulerSave(current.base, current.form))
                editing = null
              }
            },
            onCancel = { editing = null },
            onDelete = { editing = current.copy(confirmingDelete = true) },
          )
          val name = current.base
          if (name != null && current.confirmingDelete) {
            Alert(
              name,
              deleteTaskQuestion(name),
              onConfirm = {
                run(Command.SchedulerRemove(name))
                editing = null
              },
              onCancel = { editing = current.copy(confirmingDelete = false) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun Note(text: String) {
  BasicText(text, style = TextStyle(color = LocalMacColors.current.mutedText, fontSize = 12.sp))
}

@Composable
private fun TaskList(model: SchedulerModel, run: (Command) -> Unit, onEdit: (String) -> Unit) {
  if (model.tasks.isEmpty()) {
    Note(if (model.canEdit) "No tasks yet. Add one with +." else "No tasks.")
    return
  }
  SettingsGroup {
    model.tasks.forEachIndexed { index, row ->
      if (index > 0) GroupDivider()
      TaskRow(row, model.canEdit, run, onEdit)
    }
  }
}

@Composable
private fun TaskRow(row: SchedulerTaskRow, canEdit: Boolean, run: (Command) -> Unit, onEdit: (String) -> Unit) {
  val colors = LocalMacColors.current
  val name = row.task.name
  val note = TextStyle(color = colors.mutedText, fontSize = 12.sp)
  Column(Modifier.fillMaxWidth().testTag("scheduler-task-$name"), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
      BasicText(
        name,
        Modifier.weight(1f),
        style = TextStyle(color = if (row.task.enabled) colors.text else colors.mutedText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      MacPushButton("Run Now", { run(Command.SchedulerRunNow(name)) }, Modifier.testTag("scheduler-run-$name"))
      if (canEdit) {
        MacPushButton("Edit…", { onEdit(name) }, Modifier.testTag("scheduler-edit-$name"))
        MacSwitch(row.task.enabled, { run(Command.SchedulerToggle(name)) }, Modifier.testTag("scheduler-toggle-$name"))
      }
    }
    BasicText("${row.task.agent} · ${row.schedule} · next ${row.next}", style = note)
    val prompt = row.task.prompt.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
    BasicText(prompt, style = note, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (row.status.isNotEmpty()) BasicText(row.status, style = TextStyle(color = if (row.failed) colors.warning else colors.text, fontSize = 12.sp))
    row.runs.forEach { entry ->
      val open = entry.tab
      BasicText(
        "${entry.started}  ${entry.state}",
        Modifier.padding(start = Spacing.s).then(if (open != null) Modifier.macClickable { run(Command.SelectTab(open)) } else Modifier),
        style = TextStyle(color = if (entry.live) colors.text else colors.mutedText, fontSize = 12.sp),
      )
    }
  }
}

@Composable
private fun Line(label: String, content: @Composable RowScope.() -> Unit) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
    BasicText(label, Modifier.width(LABEL_WIDTH), style = TextStyle(color = LocalMacColors.current.text, fontSize = 13.sp))
    content()
  }
}

@Composable
private fun TaskEditor(editing: Editing, commandLine: String, onChange: (Editing) -> Unit, onSave: () -> Unit, onCancel: () -> Unit, onDelete: () -> Unit) {
  val colors = LocalMacColors.current
  val form = editing.form
  val change = { next: TaskForm -> onChange(editing.copy(form = next, problem = null, confirmingDelete = false)) }
  SettingsGroup {
    if (editing.base == null) {
      Line("Name") { MacTextField(form.name, { change(form.copy(name = it)) }, "scheduler-name", Modifier.weight(1f), placeholder = "daily-review") }
      GroupDivider()
    }
    Line("Agent") { ChoicePicker(form.agent, AGENTS, { it }, "scheduler-agent", { change(form.copy(agent = it)) }) }
    GroupDivider()
    Line("Folder") { MacTextField(form.folder, { change(form.copy(folder = it)) }, "scheduler-folder", Modifier.weight(1f), placeholder = "~/src") }
  }
  SettingsGroup {
    BasicText("Prompt", style = TextStyle(color = colors.text, fontSize = 13.sp))
    MacTextArea(form.prompt, { change(form.copy(prompt = it)) }, "scheduler-prompt", Modifier.fillMaxWidth())
  }
  SettingsGroup { ScheduleLines(form, change) }
  Note("Runs in a tab of the Scheduler workspace as: $commandLine")
  editing.problem?.let { BasicText(it, style = TextStyle(color = colors.warning, fontSize = 12.sp), modifier = Modifier.testTag("scheduler-problem")) }
  FormButtons(
    cancel = FormButton("Cancel", onCancel, "scheduler-cancel"),
    primary = FormButton("Save", onSave, "scheduler-save"),
    leading = if (editing.base == null) emptyList() else listOf(FormButton("Delete…", onDelete, "scheduler-delete")),
  )
}

@Composable
private fun ScheduleLines(form: TaskForm, change: (TaskForm) -> Unit) {
  val colors = LocalMacColors.current
  val segment = TextStyle(color = colors.text, fontSize = 12.sp)
  Line("Schedule") {
    MacSegmentedControl(listOf("Every", "Daily"), if (form.daily) 1 else 0, { change(form.copy(daily = it == 1)) }, segment, Modifier.testTag("scheduler-kind"))
  }
  GroupDivider()
  if (!form.daily) {
    Line("Every") {
      MacSegmentedControl(INTERVALS.map { "$it min" }, INTERVALS.indexOf(form.every).coerceAtLeast(0), { change(form.copy(every = INTERVALS[it])) }, segment, Modifier.testTag("scheduler-every"))
    }
    return
  }
  Line("Time") {
    ChoicePicker(form.hour, (0..23).toList(), { it.toString().padStart(2, '0') }, "scheduler-hour", { change(form.copy(hour = it)) }, width = 64.dp)
    MacSegmentedControl(QUARTERS.map { ":" + it.toString().padStart(2, '0') }, QUARTERS.indexOf(form.minute).coerceAtLeast(0), { change(form.copy(minute = QUARTERS[it])) }, segment)
  }
  GroupDivider()
  Line("Days") {
    (1..7).forEach { day ->
      val on = day in form.days
      Row(
        Modifier.macClickable { change(form.copy(days = if (on) form.days - day else form.days + day)) }.testTag("scheduler-day-$day"),
        verticalAlignment = Alignment.CenterVertically,
        // Tighter than the grid: a day's checkbox and its label read as one control, apart from the next day.
        horizontalArrangement = Arrangement.spacedBy(@Suppress("SpacingLiteral") 2.dp),
      ) {
        MacCheckbox(on)
        BasicText(DAY_LABELS[day - 1], style = TextStyle(color = colors.text, fontSize = 11.sp))
      }
    }
  }
}
