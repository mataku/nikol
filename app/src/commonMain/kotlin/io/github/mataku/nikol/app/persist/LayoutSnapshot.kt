package io.github.mataku.nikol.app.persist

import io.github.mataku.nikol.app.agent.AgentMark
import io.github.mataku.nikol.app.chrome.SIDEBAR_DEFAULT_WIDTH
import io.github.mataku.nikol.app.delegation.AgentRun
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.TerminalProbe
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.app.state.savedTitle
import io.github.mataku.nikol.terminal.runtime.process.Foreground
import io.github.mataku.nikol.terminal.runtime.isThisMachine

// OSC 7 comes last because any program's output can carry one, and opening a shell in a directory chosen that way can run code from it (git's core.fsmonitor, direnv).
fun tabDirectory(info: TerminalInfo, probe: TerminalProbe?, hostName: String): String? = tabDirectoryFrom(info, probe?.directory, hostName)

/** [tabDirectory] from the directory the process reports, without the rest of a probe. */
fun tabDirectoryFrom(info: TerminalInfo, reported: String?, hostName: String): String? =
  reported ?: info.directory.ifEmpty { null }?.takeIf { isThisMachine(info.directoryHost, hostName) }

// A report alone does not prove a local agent: it may come over ssh, outlive the agent, or be printed by any program.
fun tabAgent(info: TerminalInfo, foreground: Foreground?): AgentApp? {
  if (foreground == null || foreground.isShell) return null
  val app = info.agent.records.values.filterNot { it.ended }.firstNotNullOfOrNull { AgentApp.of(it.app) }
  return app?.takeIf { it != AgentApp.CODEX || foreground.name == CODEX_PROCESS }
}

private const val CODEX_PROCESS = "codex"

fun savedTab(info: TerminalInfo, probe: TerminalProbe?, hostName: String, sessions: AgentSessions): SavedTab {
  info.restoredAgent?.let { return SavedTab(tabDirectory(info, probe, hostName), it).normalized() }
  val foreground = probe?.foreground
  val agent = tabAgent(info, foreground)
  val session = if (agent != null && foreground != null) sessions.find(agent, foreground.group) else null
  // Claude Code writes a record for its own pid, which is the only proof that the foreground process is Claude Code.
  val kept = agent?.takeIf { session != null || it != AgentApp.CLAUDE_CODE }
  val directory = (if (kept != null) session?.directory else null) ?: tabDirectory(info, probe, hostName)
  return SavedTab(directory, kept?.let { SavedAgent(it.id, session?.id, stoppedSince(info), info.savedTitle) }).normalized()
}

private fun stoppedSince(info: TerminalInfo): Long? = info.agent.agents.firstOrNull()?.takeIf { it.mark != AgentMark.WORKING }?.stateSince

fun savedLayout(state: AppState, tab: (TerminalId) -> SavedTab): SavedLayout {
  val runs = state.runs.values.associateBy { it.terminal }
  return SavedLayout(
    activeWorkspace = state.workspaces.indexOfFirst { it.id == state.activeWorkspace }.coerceAtLeast(0),
    workspaces = state.workspaces.map { workspace ->
      val tabs = workspace.tabs.map { saved ->
        val run = runs[saved.terminal]?.let { savedRun(it, workspace) }
        tab(saved.terminal).copy(worker = state.terminals[saved.terminal]?.worker == true || run != null, run = run, updateRank = saved.updateRank)
      }
      SavedWorkspace(workspace.tabs.indexOfFirst { it.id == workspace.activeTab }, tabs, workspace.name, workspace.savedSplits(), workspace.updateRank, workspace.savedProject())
    },
    sidebarWidth = state.sidebarWidth.takeIf { it != SIDEBAR_DEFAULT_WIDTH },
    // Runs stay in the state after their tabs close, so their ids are counted too: an old id in the caller's conversation must not reach a new run.
    nextRun = maxOf(state.nextRun, (state.runs.keys.maxOfOrNull { it.value } ?: 0) + 1).takeIf { it > 1 },
    projectsBelow = state.projectsBelow,
  )
}

private fun Workspace.savedProject(): SavedProject? = project?.let { open -> SavedProject(open.id.value, tabs.indexOfFirst { it.id == open.orchestrator }.takeIf { it >= 0 }) }

// Without its caller's tab the run answers nobody, so it is not kept; nor is one whose agent kept no session, since a resume of it would fail into a shell.
private fun savedRun(run: AgentRun, workspace: Workspace): SavedRun? {
  if (!run.savesSession) return null
  val caller = workspace.tabs.indexOfFirst { it.id == run.caller }.takeIf { it >= 0 } ?: return null
  return SavedRun(run.id.value, run.agent, run.folder, caller, run.model, run.effort, run.directory, run.role)
}

/** The parts of [AppState] that a saved layout is made from; when they are unchanged after a command, the layout needs no new save. */
data class LayoutInputs(val workspaces: List<Workspace>, val active: WorkspaceId?, val sidebarWidth: Int, val projectsBelow: Boolean, val terminals: Map<TerminalId, List<String>>)

fun layoutInputs(state: AppState) = LayoutInputs(
  state.workspaces,
  state.activeWorkspace,
  state.sidebarWidth,
  state.projectsBelow,
  state.terminals.mapValues { (_, info) -> terminalInputs(info) },
)

private fun terminalInputs(info: TerminalInfo): List<String> {
  val running = info.agent.records.values.filterNot { it.ended }
  return listOf(info.directory, info.directoryHost, info.process) + running.map { it.app }.sorted() + running.map { "${it.id}:${it.state}:${it.stateSince}" }.sorted()
}

/** Whether a saved layout made from [after] could differ from one made from [before]. */
// The parts a layout is made from are compared by reference first, and then only for the terminals that changed: an agent's title spinner and its status reports change the state several times a second, and building and sorting every terminal's inputs twice for each change would follow the whole state rather than what changed.
fun layoutChanged(before: AppState, after: AppState): Boolean {
  if (before.workspaces !== after.workspaces || before.activeWorkspace != after.activeWorkspace || before.sidebarWidth != after.sidebarWidth || before.projectsBelow != after.projectsBelow) {
    return layoutInputs(before) != layoutInputs(after)
  }
  if (before.terminals === after.terminals) return false
  if (before.terminals.size != after.terminals.size) return true
  return after.terminals.any { (id, info) ->
    val old = before.terminals[id] ?: return true
    val touched = old.agent !== info.agent || old.directory != info.directory || old.directoryHost != info.directoryHost || old.process != info.process
    touched && terminalInputs(old) != terminalInputs(info)
  }
}
