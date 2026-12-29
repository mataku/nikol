package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.app.delegation.isWorker
import io.github.mataku.nikol.app.delegation.workspaceOfTerminal
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
import io.github.mataku.nikol.settings.core.WorkspaceOrder

/** The workspaces in the order the user sees them, which the sidebar, the menu and the keys all follow: by section, projects and the rest, and in each by the setting. [AppState.workspaces] stays in the manual order. */
fun AppState.orderedWorkspaces(): List<Workspace> = when (settings.workspaceOrder) {
  WorkspaceOrder.MANUAL -> workspaces
  WorkspaceOrder.RECENT -> workspaces.sortedByDescending { it.updateRank }
}.inSections(projectsBelow) { it }

/** [orderedWorkspaces] with their names. */
// Named by their places in the manual order: by the order shown, "Workspace 2" would become "Workspace 1" when the user types in it.
// Asked on every change of state, a title spinner's included, so it sorts once and builds no lookup.
fun AppState.namedWorkspaces(): List<Pair<Workspace, String>> {
  val places = when (settings.workspaceOrder) {
    WorkspaceOrder.MANUAL -> workspaces.withIndex()
    WorkspaceOrder.RECENT -> workspaces.withIndex().sortedByDescending { it.value.updateRank }
  }
  return places.toList().inSections(projectsBelow) { it.value }.map { (index, workspace) -> workspace to workspaceName(workspace, index) }
}

private inline fun <T> List<T>.inSections(projectsBelow: Boolean, workspace: (T) -> Workspace): List<T> {
  val (projects, others) = partition { workspace(it).project != null }
  return if (projectsBelow) others + projects else projects + others
}

/** The rank that puts a workspace above all others in the recent order. */
fun AppState.nextUpdateRank(): Int = (workspaces.maxOfOrNull { it.updateRank } ?: 0) + 1

/** The rank that puts a tab above all others of its workspace in the recent order. */
fun Workspace.nextTabRank(): Int = tabs.maxOf { it.updateRank } + 1

/** The state after the user typed in [terminal]; this same state when nothing changes, as for every key but the first. */
fun AppState.withTypedIn(terminal: TerminalId): AppState {
  val info = terminals[terminal] ?: return this
  val raised = withUpdated(terminal)
  return if (info.stopMovedWorkspace) raised.copy(terminals = raised.terminals + (terminal to info.copy(stopMovedWorkspace = false))) else raised
}

/**
 * The state after an agent in [terminal] stopped: its tab and its workspace move up once for each time the user typed there, and once for a new tab.
 *
 * Not at every stop: the stop is whatever the program in the tab reports, and a file shown with cat or the far side of an ssh session can report too.
 * Moving at every report would let it put its workspace first again and again, each time changing where ⌘1 to ⌘9 lead just before the user presses one.
 * A worker never moves its workspace, since it reports to the agent that started it, which stops in its turn.
 */
fun AppState.withAgentStopped(terminal: TerminalId): AppState {
  val info = terminals[terminal] ?: return this
  if (info.stopMovedWorkspace || isWorker(terminal)) return this
  return withUpdated(terminal).let { it.copy(terminals = it.terminals + (terminal to info.copy(stopMovedWorkspace = true))) }
}

private fun AppState.withUpdated(terminal: TerminalId): AppState {
  val workspace = workspaceOfTerminal(terminal) ?: return this
  val tab = workspace.tabs.first { it.terminal == terminal }.id
  val isLast = workspace.updateRank > 0 && workspaces.none { it.id != workspace.id && it.updateRank >= workspace.updateRank }
  val raised = workspace.withTabUpdated(callerOf(tab) ?: tab)
  if (isLast && raised === workspace) return this
  val updated = if (isLast) raised else raised.copy(updateRank = nextUpdateRank())
  return copy(workspaces = workspaces.map { if (it.id == updated.id) updated else it })
}

// A worker shows under the agent that started it and moves with it, so typing in the worker updates that agent's tab.
private fun AppState.callerOf(tab: TabId): TabId? =
  if (tab in workerTabs) workers.entries.first { (_, runs) -> runs.any { it.tab == tab } }.key else null

private fun Workspace.withTabUpdated(id: TabId): Workspace {
  val tab = tabs.firstOrNull { it.id == id } ?: return this
  if (tabs.none { it.id != id && it.updateRank >= tab.updateRank }) return this
  val rank = nextTabRank()
  return copy(tabs = tabs.map { if (it.id == id) it.copy(updateRank = rank) else it })
}

/**
 * Whether a row of a tab went from working to done, failed or asking for input between [before] and [after].
 *
 * A row not seen working does not count: a tab restored at a launch holds no record until its agent reports, so every restored agent's first report would move its workspace.
 * What runs under a row does not count either, since the row is still working then.
 */
fun agentStopped(before: AgentRecords, after: AgentRecords): Boolean = after.rowIds.any { id ->
  before.records[id]?.state == State.WORKING && after.records.getValue(id).state in STOPPED
}

private val STOPPED = setOf(State.DONE, State.ERROR, State.BLOCKED)
