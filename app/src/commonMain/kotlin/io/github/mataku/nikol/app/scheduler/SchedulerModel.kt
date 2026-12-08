package io.github.mataku.nikol.app.scheduler

import io.github.mataku.nikol.app.delegation.scheduledAgent
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.terminal.ProgramStatus.State

private val DAY_LABELS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val WEEKDAYS = (1..5).toSet()
private val WEEKEND = setOf(6, 7)

data class SchedulerRunRow(val tab: TabId?, val started: String, val state: String, val live: Boolean)

data class SchedulerTaskRow(
  val task: ScheduledTask,
  val schedule: String,
  val next: String,
  val status: String,
  val failed: Boolean,
  val runs: List<SchedulerRunRow>,
)

/** What the scheduler's side pane shows. */
data class SchedulerModel(
  val path: String,
  val problems: List<String>,
  val canEdit: Boolean,
  val tasks: List<SchedulerTaskRow>,
  val needsYou: Boolean,
) {
  fun row(name: String): SchedulerTaskRow? = tasks.firstOrNull { it.task.name == name }
}

fun Schedule.text(): String = when (this) {
  is Schedule.Every -> "every $minutes min"
  is Schedule.Daily -> {
    val time = "${twoDigits(hour)}:${twoDigits(minute)}"
    when (days) {
      ALL_DAYS -> "daily $time"
      WEEKDAYS -> "weekdays $time"
      WEEKEND -> "weekends $time"
      else -> days.sorted().joinToString(" ") { DAY_LABELS[it - 1] } + " $time"
    }
  }
}

fun clockText(at: Long, now: Long, calendar: LocalCalendar): String {
  val moment = calendar.at(at)
  val time = "${twoDigits(moment.hour)}:${twoDigits(moment.minute)}"
  return if (moment.day == calendar.at(now).day) time else "${DAY_LABELS[moment.weekday - 1]} $time"
}

private fun stateWord(info: TerminalInfo?): String {
  val records = info?.agent?.records?.values?.filter { !it.ended }.orEmpty()
  return when {
    records.any { it.state == State.BLOCKED } -> "needs you"
    records.any { it.state == State.WORKING } -> "working"
    records.any { it.state == State.ERROR } -> "error"
    records.any { it.state == State.DONE } -> "finished"
    records.any { it.state == State.IDLE } -> "idle"
    else -> "running"
  }
}

fun AppState.schedulerModel(path: String, now: Long, calendar: LocalCalendar): SchedulerModel {
  val tabs = workspaces.flatMap { it.tabs }.associate { it.terminal to it.id }
  val file = scheduler.file
  val rows = file.tasks.map { task ->
    val runs = scheduler.runs.filter { it.task == task.name }.sortedByDescending { it.startedAt }
    val live = runs.firstOrNull { it.endedAt == null }
    val fired = scheduler.fired[task.name]
    val status = when {
      live != null -> stateWord(terminals[live.terminal])
      fired == null -> ""
      fired.outcome == FireOutcome.STARTED -> "ran ${clockText(fired.at, now, calendar)}"
      fired.outcome == FireOutcome.SKIPPED -> "skipped ${clockText(fired.at, now, calendar)}: ${fired.detail}"
      else -> "did not start: ${fired.detail}"
    }
    SchedulerTaskRow(
      task = task,
      schedule = task.schedule.text(),
      next = if (task.enabled) task.schedule.nextFire(now, calendar)?.let { clockText(it, now, calendar) }.orEmpty() else "off",
      status = status,
      failed = live == null && fired?.outcome == FireOutcome.FAILED,
      runs = runs.map { run ->
        val state = run.endedAt?.let { "ended ${clockText(it, now, calendar)}" } ?: stateWord(terminals[run.terminal])
        SchedulerRunRow(tabs[run.terminal], clockText(run.startedAt, now, calendar), state, run.endedAt == null)
      },
    )
  }
  return SchedulerModel(
    path = path,
    problems = listOfNotNull(scheduler.readFailure, file.failure, scheduler.saveFailure) + file.problems,
    canEdit = scheduler.readFailure == null && file.failure == null,
    tasks = rows,
    needsYou = rows.any { row -> row.runs.any { it.live && it.state == "needs you" } },
  )
}

private fun twoDigits(value: Int): String = value.toString().padStart(2, '0')

/** What a run of [agent] types, from the same definition the launch uses, with the prompt left as a placeholder. */
fun Settings.scheduledLine(agent: String): String {
  val definition = scheduledAgent(agent, agents, scheduler.saveHistory) ?: return agent
  val env = definition.env.entries.joinToString("") { (name, value) -> "$name=$value " }
  return env + (listOf(definition.program) + definition.args + "--").joinToString(" ") + " <prompt>"
}

/** Whether a run waits for the user, for the dot on the scheduler's button. */
fun SchedulerState.needsYou(state: AppState): Boolean =
  runs.any { run -> run.endedAt == null && state.terminals[run.terminal]?.agent?.isBlocked == true }
