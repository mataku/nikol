package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.project.Project
import io.github.mataku.nikol.app.project.ProjectForm
import io.github.mataku.nikol.app.project.ProjectId

fun AppState.projectOf(workspace: Workspace): Project? = workspace.project?.let { open -> projects.firstOrNull { it.id == open.id } }

/** What the form opens with: the project's own values, or for a new one the folder that was on screen. */
fun AppState.projectFormStart(form: OpenProjectForm): ProjectForm =
  projects.firstOrNull { it.id == form.id }?.let(ProjectForm::of) ?: ProjectForm(repositories = form.folder.orEmpty())

fun AppState.workspaceOfProject(id: ProjectId): Workspace? = workspaces.firstOrNull { it.project?.id == id }

/**
 * Whether [workspace]'s orchestrator runs, or was started so recently that it may still be on its way.
 * A script that failed, as when the repository's folder is gone, ends before Nikol sees anything but the shell in front, so the shell alone tells it once [START_MILLIS] have passed.
 */
fun AppState.hasOrchestrator(workspace: Workspace, now: Long): Boolean {
  val project = workspace.project ?: return false
  val terminal = workspace.tabs.firstOrNull { it.id == project.orchestrator }?.terminal ?: return false
  val info = terminals[terminal] ?: return false
  return info.unreachable != null || !info.foregroundIsShell || now - project.startedAt < START_MILLIS
}

// Over what a shell with a slow startup file takes to run the line, so that a second click does not start a second orchestrator.
const val START_MILLIS = 15_000L

/** Whether [terminal] is the tab a project's orchestrator was started in. */
fun AppState.isProjectOrchestrator(terminal: TerminalId): Boolean =
  workspaces.any { workspace -> workspace.project?.let { open -> workspace.tabs.any { it.id == open.orchestrator && it.terminal == terminal } } == true }

/**
 * The state after what is in front in [terminal] changed from [before] at [time]: its project loses the orchestrator once that exited, or once the user runs something else where it never started.
 * Without a report, only after [START_MILLIS]: until then the programs of the shell's startup files come and go in front as well.
 */
fun AppState.withForegroundOfProject(terminal: TerminalId, before: TerminalInfo, isShell: Boolean, time: Long): AppState {
  if (isShell == before.foregroundIsShell && !before.agentReportedSinceShell) return this
  val tab = tabOf(terminal) ?: return this
  val project = workspaceOf(tab)?.project?.takeIf { it.orchestrator == tab } ?: return this
  val ended = if (isShell) before.agentReportedSinceShell || time - project.startedAt >= START_MILLIS else before.foregroundIsShell && time - project.startedAt >= START_MILLIS
  if (!ended) return this
  return copy(workspaces = workspaces.map { if (it.project != null && it.project.orchestrator == tab) it.copy(project = it.project.copy(orchestrator = null)) else it })
}

/** The projects with [project] in place of the one of its id, or added, in the order they are listed. */
fun List<Project>.with(project: Project): List<Project> =
  (filterNot { it.id == project.id } + project).sortedWith(PROJECT_ORDER)

val PROJECT_ORDER: Comparator<Project> = compareBy<Project, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.id.value }
