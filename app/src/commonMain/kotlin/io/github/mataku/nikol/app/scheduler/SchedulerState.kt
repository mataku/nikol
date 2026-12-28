package io.github.mataku.nikol.app.scheduler

import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.OpenTaskForm
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.WorkspaceId

const val SCHEDULER_NAME = "Scheduler"

// The side pane takes the place of a side lens, as only one side shows at a time; a slash cannot be in a lens's folder name, so no lens can take this id.
const val SCHEDULER_SIDE = "/scheduler"

enum class FireOutcome { STARTED, SKIPPED, FAILED }

data class Fired(val outcome: FireOutcome, val at: Long, val detail: String? = null)

data class SchedulerState(
  val file: TaskFile = TaskFile.EMPTY,
  val readFailure: String? = null,
  val saveFailure: String? = null,
  val runs: List<ScheduledRun> = emptyList(),
  val fired: Map<String, Fired> = emptyMap(),
  val workspace: WorkspaceId? = null,
) {
  // Built once per value: the store asks it on every change of a terminal's foreground program.
  val terminals: Set<TerminalId> by lazy { runs.mapTo(HashSet()) { it.terminal } }
}

/** Where the scheduler writes its run's prompt and start script, and the task file. */
interface SchedulerFiles {
  val home: String

  fun runFolder(task: String): String

  /** Writes [prompt] and [script] into the task's run folder and returns the script's path, or null when they cannot be written. */
  fun writeLaunch(task: String, prompt: String, script: String): String?

  /** Saves the task file through any link to it; a failure comes back as `scheduler.file.saveFailed`. Must not block. */
  fun save(text: String)

  companion object {
    val NONE = object : SchedulerFiles {
      override val home = ""

      override fun runFolder(task: String) = ""

      override fun writeLaunch(task: String, prompt: String, script: String): String? = null

      override fun save(text: String) = Unit
    }
  }
}

/** Why the task file cannot be changed, or null when it can. */
val SchedulerState.unchangeable: String? get() = readFailure ?: file.failure

/** Why [form] cannot be saved over the task named [base], or as a new one without it. */
fun SchedulerState.taskFormProblem(base: String?, form: TaskForm): String? = when {
  unchangeable != null -> unchangeable
  // Saved all the same, it would be added as a new task, switched on, under a form that says it changes one.
  base != null && file.tasks.none { it.name == base } -> "$base is no longer a task in $TASK_FILE_NAME"
  else -> file.problemOf(base, form)
}

/** What the form opens with: the task's own values, or for a new one the folder that was on screen. */
fun AppState.taskFormStart(form: OpenTaskForm): TaskForm =
  scheduler.file.tasks.firstOrNull { it.name == form.base }?.let(TaskForm::of) ?: TaskForm(folder = form.folder.orEmpty())

/** [folder] as a task file names it: under `~` when it is in [home]. */
fun shortFolder(folder: String, home: String): String = if (home.isNotEmpty() && (folder == home || folder.startsWith("$home/"))) "~" + folder.removePrefix(home) else folder

fun folderOf(folder: String, home: String): String = if (folder == "~" || folder.startsWith("~/")) home + folder.drop(1) else folder

/** The state without the scheduler's workspace, which is not saved: its runs end when Nikol quits, and none comes back. */
fun AppState.withoutSchedulerWorkspace(): AppState {
  val id = scheduler.workspace ?: return this
  val rest = workspaces.filter { it.id != id }
  return copy(workspaces = rest, activeWorkspace = activeWorkspace.takeIf { it != id } ?: rest.firstOrNull()?.id)
}
