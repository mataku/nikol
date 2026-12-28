package io.github.mataku.nikol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import io.github.mataku.nikol.app.scheduler.SchedulerModel
import io.github.mataku.nikol.app.scheduler.SchedulerTaskRow
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.ui.core.CloseCross
import io.github.mataku.nikol.ui.core.Spacing
import io.github.mataku.nikol.ui.core.mac.GroupDivider
import io.github.mataku.nikol.ui.core.mac.LocalMacColors
import io.github.mataku.nikol.ui.core.mac.MacColors
import io.github.mataku.nikol.ui.core.mac.MacPushButton
import io.github.mataku.nikol.ui.core.mac.MacSwitch
import io.github.mataku.nikol.ui.core.mac.SettingsGroup
import io.github.mataku.nikol.ui.core.mac.macClickable
import io.github.mataku.nikol.ui.core.opaque

/** The scheduler's side pane: the tasks with their runs. A task is added and changed in a window of its own, which the pane's buttons open. */
@Composable
fun SchedulerPane(model: SchedulerModel, theme: Theme, run: (Command) -> Unit, modifier: Modifier = Modifier, onClose: (() -> Unit)? = null) {
  val colors = remember(theme) { MacColors.from(theme) }
  CompositionLocalProvider(LocalMacColors provides colors) {
    Column(modifier.background(Color(opaque(theme.chrome))).testTag("scheduler-pane")) {
      Row(Modifier.fillMaxWidth().height(Spacing.grid(7)).padding(horizontal = Spacing.l), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        BasicText("Scheduler", Modifier.weight(1f), style = TextStyle(color = colors.mutedText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (model.canEdit) MacPushButton("+", { run(Command.OpenTaskForm()) }, Modifier.testTag("scheduler-add"))
        onClose?.let { close -> CloseCross(colors.mutedText, close, Modifier.testTag("scheduler-close")) }
      }
      Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = Spacing.l, end = Spacing.l, bottom = Spacing.l, top = Spacing.s),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
      ) {
        model.problems.forEach { BasicText(it, style = TextStyle(color = colors.warning, fontSize = 12.sp)) }
        TaskList(model, run)
        Note("Tasks run only while Nikol is open. They are kept in ${model.path}.")
      }
    }
  }
}

@Composable
private fun Note(text: String) {
  BasicText(text, style = TextStyle(color = LocalMacColors.current.mutedText, fontSize = 12.sp))
}

@Composable
private fun TaskList(model: SchedulerModel, run: (Command) -> Unit) {
  if (model.tasks.isEmpty()) {
    Note(if (model.canEdit) "No tasks yet. Add one with +." else "No tasks.")
    return
  }
  SettingsGroup {
    model.tasks.forEachIndexed { index, row ->
      if (index > 0) GroupDivider()
      TaskRow(row, model.canEdit, run)
    }
  }
}

@Composable
private fun TaskRow(row: SchedulerTaskRow, canEdit: Boolean, run: (Command) -> Unit) {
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
        MacPushButton("Edit…", { run(Command.OpenTaskForm(name)) }, Modifier.testTag("scheduler-edit-$name"))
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
