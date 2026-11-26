package io.github.mataku.nikol.state

import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.agent.AgentRow
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SettingsLoad
import io.github.mataku.nikol.terminal.directoryName
import kotlin.jvm.JvmInline

@JvmInline
value class TerminalId(val value: Int)

@JvmInline
value class WorkspaceId(val value: Int)

data class TerminalInfo(
  val title: String = "",
  val directory: String = "",
  val agent: AgentRecords = AgentRecords(),
)

data class Workspace(val id: WorkspaceId, val terminal: TerminalId)

data class AgentGroup(val workspace: WorkspaceId, val name: String, val agents: List<AgentRow>)

data class AppState(
  val terminals: Map<TerminalId, TerminalInfo> = emptyMap(),
  val workspaces: List<Workspace> = emptyList(),
  val activeWorkspace: WorkspaceId? = null,
  val quitting: Boolean = false,
  val pendingPaste: PendingPaste? = null,
  val showingShortcuts: Boolean = false,
  val settings: Settings = Settings(),
  val settingsLoad: SettingsLoad = SettingsLoad.OK,
  val showingSettings: Boolean = false,
  // Not false at the start: a report arriving before the window's first focus event would stay unread in the workspace on screen.
  val windowFocused: Boolean = true,
) {
  val active: TerminalId? get() = workspaces.firstOrNull { it.id == activeWorkspace }?.terminal

  fun workspaceName(workspace: Workspace): String {
    val info = terminals[workspace.terminal]
    return info?.directory?.let(::directoryName)?.ifEmpty { null }
      ?: info?.title?.ifEmpty { null }
      ?: "Workspace ${workspaces.indexOf(workspace) + 1}"
  }

  val agentGroups: List<AgentGroup>
    get() = workspaces
      .mapNotNull { workspace ->
        val info = terminals[workspace.terminal]
        val agents = info?.agent?.agents(info.title, directoryName(info.directory)).orEmpty()
        if (agents.isEmpty()) null else AgentGroup(workspace.id, workspaceName(workspace), agents)
      }
      .sortedBy { group -> group.agents.minOf { it.urgency } }
}

data class PendingPaste(val id: TerminalId, val text: String)
