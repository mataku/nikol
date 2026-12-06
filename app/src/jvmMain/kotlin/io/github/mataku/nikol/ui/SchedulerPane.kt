package io.github.mataku.nikol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.scheduler.AGENTS
import io.github.mataku.nikol.scheduler.INTERVALS
import io.github.mataku.nikol.scheduler.QUARTERS
import io.github.mataku.nikol.scheduler.SchedulerModel
import io.github.mataku.nikol.scheduler.SchedulerTaskRow
import io.github.mataku.nikol.scheduler.TaskForm
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.ui.mac.ChoicePicker
import io.github.mataku.nikol.ui.mac.LocalMacColors
import io.github.mataku.nikol.ui.mac.MacCheckbox
import io.github.mataku.nikol.ui.mac.MacColors
import io.github.mataku.nikol.ui.mac.MacPushButton
import io.github.mataku.nikol.ui.mac.MacSegmentedControl
import io.github.mataku.nikol.ui.mac.MacSwitch
import io.github.mataku.nikol.ui.mac.MacTextArea
import io.github.mataku.nikol.ui.mac.MacTextField
import io.github.mataku.nikol.ui.mac.macClickable

private val DAY_LABELS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private const val LABEL_WIDTH = 64

/** A task being added ([base] null) or changed. */
private data class Editing(val base: String?, val form: TaskForm, val problem: String? = null, val confirmingDelete: Boolean = false)

/**
 * The scheduler's side pane: the tasks with their runs, and the form that adds or changes one. [problemOf] checks a form against the file,
 * [commandLine] gives what a run of an agent types, as the launch builds it, and [folder] is the folder a new task starts with.
 */
@Composable
fun SchedulerPane(
  model: SchedulerModel,
  theme: Theme,
  run: (Command) -> Unit,
  problemOf: (String?, TaskForm) -> String?,
  commandLine: (String) -> String,
  folder: String,
  modifier: Modifier = Modifier,
) {
  val colors = remember(theme) { MacColors.from(theme) }
  var editing by remember { mutableStateOf<Editing?>(null) }
  CompositionLocalProvider(LocalMacColors provides colors) {
    Column(
      modifier.background(colors.background).verticalScroll(rememberScrollState()).padding(Spacing.l).testTag("scheduler-pane"),
      verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        BasicText("Scheduler", Modifier.weight(1f), style = TextStyle(color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
        BasicText("×", Modifier.macClickable { run(Command.ToggleScheduler) }.testTag("scheduler-close"), style = TextStyle(color = colors.mutedText, fontSize = 16.sp))
      }
      model.problems.forEach { BasicText(it, style = TextStyle(color = colors.warning, fontSize = 12.sp)) }
      val current = editing
      if (current == null) {
        TaskList(model, run) { name -> model.row(name)?.let { editing = Editing(name, TaskForm.of(it.task)) } }
        if (model.canEdit) MacPushButton("New task", { editing = Editing(null, TaskForm(folder = folder)) }, Modifier.testTag("scheduler-new"))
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
          onDelete = {
            val name = current.base
            if (name != null && current.confirmingDelete) {
              run(Command.SchedulerRemove(name))
              editing = null
            } else {
              editing = current.copy(confirmingDelete = true)
            }
          },
        )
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
  if (model.tasks.isEmpty()) Note("No tasks yet.")
  model.tasks.forEach { row -> TaskRow(row, model.canEdit, run, onEdit) }
}

@Composable
private fun TaskRow(row: SchedulerTaskRow, canEdit: Boolean, run: (Command) -> Unit, onEdit: (String) -> Unit) {
  val colors = LocalMacColors.current
  val name = row.task.name
  Column(Modifier.fillMaxWidth().testTag("scheduler-task-$name"), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
      BasicText(
        name,
        Modifier.weight(1f).macClickable(enabled = canEdit) { onEdit(name) },
        style = TextStyle(color = if (row.task.enabled) colors.text else colors.mutedText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      MacPushButton("Run now", { run(Command.SchedulerRunNow(name)) }, Modifier.testTag("scheduler-run-$name"))
      if (canEdit) MacSwitch(row.task.enabled, { run(Command.SchedulerToggle(name)) }, Modifier.testTag("scheduler-toggle-$name"))
    }
    Note("${row.task.agent} · ${row.schedule} · next ${row.next}")
    val prompt = row.task.prompt.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
    BasicText(prompt, style = TextStyle(color = colors.mutedText, fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
    BasicText(label, Modifier.width(LABEL_WIDTH.dp), style = TextStyle(color = LocalMacColors.current.mutedText, fontSize = 12.sp))
    content()
  }
}

@Composable
private fun TaskEditor(editing: Editing, commandLine: String, onChange: (Editing) -> Unit, onSave: () -> Unit, onCancel: () -> Unit, onDelete: () -> Unit) {
  val colors = LocalMacColors.current
  val form = editing.form
  val change = { next: TaskForm -> onChange(editing.copy(form = next, problem = null, confirmingDelete = false)) }
  val segment = TextStyle(color = colors.text, fontSize = 12.sp)
  BasicText(if (editing.base == null) "New task" else "Edit ${editing.base}", style = TextStyle(color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
  editing.problem?.let { BasicText(it, style = TextStyle(color = colors.warning, fontSize = 12.sp)) }
  if (editing.base == null) Line("Name") { MacTextField(form.name, { change(form.copy(name = it)) }, "scheduler-name", Modifier.weight(1f), placeholder = "daily-review") }
  Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
    BasicText("Prompt", style = TextStyle(color = colors.mutedText, fontSize = 12.sp))
    MacTextArea(form.prompt, { change(form.copy(prompt = it)) }, "scheduler-prompt", Modifier.fillMaxWidth())
  }
  Line("Folder") { MacTextField(form.folder, { change(form.copy(folder = it)) }, "scheduler-folder", Modifier.weight(1f), placeholder = "~/src") }
  Line("Agent") { ChoicePicker(form.agent, AGENTS, { it }, "scheduler-agent", { change(form.copy(agent = it)) }) }
  Line("Schedule") {
    MacSegmentedControl(listOf("Every", "Daily"), if (form.daily) 1 else 0, { change(form.copy(daily = it == 1)) }, segment, Modifier.testTag("scheduler-kind"))
  }
  if (!form.daily) {
    Line("Every") {
      MacSegmentedControl(INTERVALS.map { "$it min" }, INTERVALS.indexOf(form.every).coerceAtLeast(0), { change(form.copy(every = INTERVALS[it])) }, segment, Modifier.testTag("scheduler-every"))
    }
  } else {
    Line("Time") {
      ChoicePicker(form.hour, (0..23).toList(), { it.toString().padStart(2, '0') }, "scheduler-hour", { change(form.copy(hour = it)) }, width = 64.dp)
      MacSegmentedControl(QUARTERS.map { ":" + it.toString().padStart(2, '0') }, QUARTERS.indexOf(form.minute).coerceAtLeast(0), { change(form.copy(minute = QUARTERS[it])) }, segment)
    }
    Line("Days") {
      (1..7).forEach { day ->
        val on = day in form.days
        Row(
          Modifier.macClickable { change(form.copy(days = if (on) form.days - day else form.days + day)) }.testTag("scheduler-day-$day"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          MacCheckbox(on)
          BasicText(DAY_LABELS[day - 1], style = TextStyle(color = colors.text, fontSize = 11.sp))
        }
      }
    }
  }
  Note("Runs in a tab of the Scheduler workspace as: $commandLine")
  Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
    MacPushButton("Save", onSave, Modifier.testTag("scheduler-save"))
    MacPushButton("Cancel", onCancel, Modifier.testTag("scheduler-cancel"))
    if (editing.base != null) {
      MacPushButton(if (editing.confirmingDelete) "Click again to delete it and close its runs" else "Delete", onDelete, Modifier.testTag("scheduler-delete"))
    }
  }
}
