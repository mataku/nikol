package io.github.mataku.nikol.persist

import io.github.mataku.nikol.agent.AgentMark
import io.github.mataku.nikol.chrome.SIDEBAR_DEFAULT_WIDTH
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.TerminalProbe
import io.github.mataku.nikol.state.savedTitle
import io.github.mataku.nikol.terminal.Foreground
import io.github.mataku.nikol.terminal.isThisMachine

// OSC 7 comes last because any program's output can carry one, and opening a shell in a directory chosen that way can run code from it (git's core.fsmonitor, direnv).
fun tabDirectory(info: TerminalInfo, probe: TerminalProbe?, hostName: String): String? =
  probe?.directory ?: info.directory.ifEmpty { null }?.takeIf { isThisMachine(info.directoryHost, hostName) }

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

fun savedLayout(state: AppState, tab: (TerminalId) -> SavedTab): SavedLayout = SavedLayout(
  activeWorkspace = state.workspaces.indexOfFirst { it.id == state.activeWorkspace }.coerceAtLeast(0),
  workspaces = state.workspaces.map { workspace ->
    SavedWorkspace(workspace.tabs.indexOfFirst { it.id == workspace.activeTab }, workspace.tabs.map { tab(it.terminal) }, workspace.name)
  },
  sidebarWidth = state.sidebarWidth.takeIf { it != SIDEBAR_DEFAULT_WIDTH },
)
