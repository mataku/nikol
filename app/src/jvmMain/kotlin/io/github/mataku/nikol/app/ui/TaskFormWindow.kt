package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.scheduler.AGENTS
import io.github.mataku.nikol.app.scheduler.INTERVALS
import io.github.mataku.nikol.app.scheduler.QUARTERS
import io.github.mataku.nikol.app.scheduler.TaskForm
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.OpenTaskForm
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.Alert
import io.github.mataku.nikol.ui.core.mac.AlertQuestion
import io.github.mataku.nikol.ui.core.mac.ChoicePicker
import io.github.mataku.nikol.ui.core.mac.FormButton
import io.github.mataku.nikol.ui.core.mac.FormButtons
import io.github.mataku.nikol.ui.core.mac.FormKeys
import io.github.mataku.nikol.ui.core.mac.GroupDivider
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MacCheckbox
import io.github.mataku.nikol.ui.core.mac.MacColors
import io.github.mataku.nikol.ui.core.mac.MacSegmentedControl
import io.github.mataku.nikol.ui.core.mac.MacTextArea
import io.github.mataku.nikol.ui.core.mac.MacTextField
import io.github.mataku.nikol.ui.core.mac.MenuBarContent
import io.github.mataku.nikol.ui.core.mac.SettingsGroup
import io.github.mataku.nikol.ui.core.mac.macClickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

private val DAY_LABELS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

fun deleteTaskQuestion(name: String): AlertQuestion =
  AlertQuestion("Delete $name?", "The task is removed from the task file, and its runs' tabs close.", "Delete", returnConfirms = false, destructive = true)

/**
 * A scheduled task's form in a window of its own; [initial] is what the form opens with. [problemOf] checks a form against the task file,
 * and [commandLine] gives what a run of an agent types, as the launch builds it.
 */
@Composable
fun TaskFormWindow(
  open: OpenTaskForm,
  initial: TaskForm,
  problemOf: (String?, TaskForm) -> String?,
  commandLine: (String) -> String,
  frontRequests: Int,
  keys: KeyMap,
  menuBar: MenuBarContent<Command>,
  theme: Theme,
  onCommand: (Command) -> Unit,
) {
  FormWindow(if (open.base == null) "New Task" else "Edit Task", DpSize(560.dp, 600.dp), frontRequests, keys, menuBar, theme) { closeRequests, modifier ->
    TaskFormScreen(open, initial, closeRequests, theme, problemOf, commandLine, onCommand, modifier)
  }
}

/** What [TaskFormWindow] shows. Each rise of [closeRequests] asks to close it, which asks the user first when something typed would be lost. */
@Composable
fun TaskFormScreen(
  open: OpenTaskForm,
  initial: TaskForm,
  closeRequests: Int,
  theme: Theme,
  problemOf: (String?, TaskForm) -> String?,
  commandLine: (String) -> String,
  onCommand: (Command) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = remember(theme) { MacColors.from(theme) }
  // By the task: the form of another one starts with its own values.
  CompositionLocalProvider(LocalMacColors provides colors) { key(open.base) { TaskFields(open, initial, closeRequests, problemOf, commandLine, onCommand, modifier) } }
}

@Composable
private fun TaskFields(open: OpenTaskForm, initial: TaskForm, closeRequests: Int, problemOf: (String?, TaskForm) -> String?, commandLine: (String) -> String, onCommand: (Command) -> Unit, modifier: Modifier) {
  val base = open.base
  val colors = LocalMacColors.current
  // Kept from when the form opened: a new task starts with the folder on screen, which changes as the user moves between tabs, and a task's own values change when its file does.
  val opened = remember { initial }
  var form by remember { mutableStateOf(opened) }
  var problem by remember { mutableStateOf<String?>(null) }
  var closing by remember { mutableStateOf(false) }
  var deleting by remember { mutableStateOf(false) }
  val handled = remember { closeRequests }
  val first = remember { FocusRequester() }
  val change = { next: TaskForm ->
    form = next
    problem = null
  }
  val close = { if (form == opened) onCommand(Command.CloseTaskForm) else closing = true }
  val save = {
    problem = problemOf(base, form)
    if (problem == null) onCommand(Command.SchedulerSave(base, form))
  }
  LaunchedEffect(Unit) { first.requestFocus() }
  LaunchedEffect(closeRequests) { if (closeRequests != handled) close() }
  LaunchedEffect(open.wanted) { if (open.wanted != null) close() }
  if (closing) {
    Alert(
      Unit,
      DISCARD_FORM,
      onConfirm = { onCommand(Command.CloseTaskForm) },
      onCancel = {
        closing = false
        onCommand(Command.KeepTaskForm)
      },
    )
  }
  if (base != null && deleting) Alert(base, deleteTaskQuestion(base), onConfirm = { onCommand(Command.SchedulerRemove(base)) }, onCancel = { deleting = false })
  val note = TextStyle(color = colors.mutedText, fontSize = 12.sp)
  FormKeys(onSubmit = save, onCancel = close, modifier = modifier) {
    Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
      Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        SettingsGroup(outlined = false) {
          FormLine("Name") {
            // A task keeps its name: its runs' folder and tabs go by it. In the text's own color, since the muted one is a placeholder's.
            if (base != null) BasicText(base, style = TextStyle(color = colors.text, fontSize = 13.sp))
            else MacTextField(form.name, { change(form.copy(name = it)) }, "scheduler-name", Modifier.weight(1f).focusRequester(first), placeholder = "daily-review", outlined = false)
          }
          GroupDivider()
          FormLine("Agent") { ChoicePicker(form.agent, AGENTS, { it }, "scheduler-agent", { change(form.copy(agent = it)) }) }
          GroupDivider()
          FormLine("Folder") { MacTextField(form.folder, { change(form.copy(folder = it)) }, "scheduler-folder", Modifier.weight(1f), placeholder = "~/src", outlined = false) }
        }
        FormArea("Prompt", null) {
          MacTextArea(
            form.prompt,
            { change(form.copy(prompt = it)) },
            "scheduler-prompt",
            Modifier.fillMaxWidth().then(if (base != null) Modifier.focusRequester(first) else Modifier),
            minLines = 8,
            maxLines = 30,
            outlined = false,
          )
        }
        SettingsGroup(outlined = false) { ScheduleLines(form, change) }
        BasicText("Runs in a tab of the Scheduler workspace as: ${commandLine(form.agent)}", style = note)
      }
      problem?.let { BasicText(it, style = note.copy(color = colors.warning), modifier = Modifier.testTag("scheduler-problem")) }
      FormButtons(
        cancel = FormButton("Cancel", close, "scheduler-cancel"),
        primary = FormButton(if (base == null) "Create" else "Save", save, "scheduler-save"),
        leading = if (base == null) emptyList() else listOf(FormButton("Delete…", { deleting = true }, "scheduler-delete")),
      )
    }
  }
}

@Composable
private fun ScheduleLines(form: TaskForm, change: (TaskForm) -> Unit) {
  val colors = LocalMacColors.current
  val segment = TextStyle(color = colors.text, fontSize = 12.sp)
  FormLine("Schedule") {
    MacSegmentedControl(listOf("Every", "Daily"), if (form.daily) 1 else 0, { change(form.copy(daily = it == 1)) }, segment, Modifier.testTag("scheduler-kind"))
  }
  GroupDivider()
  if (!form.daily) {
    FormLine("Every") {
      MacSegmentedControl(INTERVALS.map { "$it min" }, INTERVALS.indexOf(form.every).coerceAtLeast(0), { change(form.copy(every = INTERVALS[it])) }, segment, Modifier.testTag("scheduler-every"))
    }
    return
  }
  FormLine("Time") {
    ChoicePicker(form.hour, (0..23).toList(), { it.toString().padStart(2, '0') }, "scheduler-hour", { change(form.copy(hour = it)) }, width = 64.dp)
    MacSegmentedControl(QUARTERS.map { ":" + it.toString().padStart(2, '0') }, QUARTERS.indexOf(form.minute).coerceAtLeast(0), { change(form.copy(minute = QUARTERS[it])) }, segment)
  }
  GroupDivider()
  FormLine("Days") {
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
