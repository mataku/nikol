package io.github.mataku.nikol.state

import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.agent.AgentRow
import io.github.mataku.nikol.notice.NoticeKind
import io.github.mataku.nikol.persist.AgentApp
import io.github.mataku.nikol.persist.SavedAgent
import io.github.mataku.nikol.run.AgentRun
import io.github.mataku.nikol.run.RunId
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SettingsLoad
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.terminal.ThemeProblem
import io.github.mataku.nikol.terminal.directoryName
import io.github.mataku.nikol.terminal.visibleText
import kotlin.jvm.JvmInline

@JvmInline
value class TerminalId(val value: Int)

@JvmInline
value class WorkspaceId(val value: Int)

@JvmInline
value class TabId(val value: Int)

@JvmInline
value class NoticeId(val value: Int)

// The names are taken when the notice is made, so that its text stays whole after the tab closes or the agent clears.
data class Notice(val id: NoticeId, val kind: NoticeKind, val tab: TabId, val agent: String, val workspace: String)

data class TerminalInfo(
  val title: String = "",
  val directory: String = "",
  val directoryHost: String = "",
  val process: String = "",
  val foregroundIsShell: Boolean = true,
  val agent: AgentRecords = AgentRecords(),
  // A restored agent has not started yet when the layout is next saved, so without this the saved session would be lost.
  val restoredAgent: SavedAgent? = null,
)

val TerminalInfo.runningAgent: AgentApp?
  get() = if (foregroundIsShell) null else agent.records.values.filterNot { it.ended }.firstNotNullOfOrNull { AgentApp.of(it.app) }

data class Tab(val id: TabId, val terminal: TerminalId)

data class Workspace(val id: WorkspaceId, val tabs: List<Tab>, val activeTab: TabId) {
  init {
    require(tabs.any { it.id == activeTab }) { "workspace ${id.value} has no tab ${activeTab.value}" }
  }

  val activeTerminal: TerminalId get() = tabs.first { it.id == activeTab }.terminal
}

data class TabAgent(val tab: TabId, val row: AgentRow)

sealed interface TabLabel {
  val name: String

  data class Agent(val app: String, override val name: String) : TabLabel

  data class Program(override val name: String) : TabLabel
}

data class AgentGroup(val workspace: WorkspaceId, val name: String, val agents: List<TabAgent>)

data class AppState(
  val terminals: Map<TerminalId, TerminalInfo> = emptyMap(),
  val workspaces: List<Workspace> = emptyList(),
  val activeWorkspace: WorkspaceId? = null,
  val quitting: Boolean = false,
  val pendingPaste: PendingPaste? = null,
  val pendingClose: PendingClose? = null,
  val showingShortcuts: Boolean = false,
  val showingNewTabMenu: Boolean = false,
  // Made when the menu opens, for the line under Orchestrate with Agents; the role itself is not kept, since its instructions may be long.
  val orchestratorSummary: String? = null,
  val settings: Settings = Settings(),
  val settingsLoad: SettingsLoad = SettingsLoad.OK,
  val showingSettings: Boolean = false,
  val showingAbout: Boolean = false,
  val popupMod: String? = null,
  val notices: List<Notice> = emptyList(),
  // Not false at the start: a report arriving before the window's first focus event would stay unread in the workspace on screen.
  val windowFocused: Boolean = true,
  val theme: Theme = Theme.DEFAULT,
  val themeProblem: ThemeProblem? = null,
  val systemDark: Boolean = true,
  val panelHidden: Boolean = false,
  val sideMod: String? = null,
  val runs: Map<RunId, AgentRun> = emptyMap(),
) {
  val currentWorkspace: Workspace? get() = workspaces.firstOrNull { it.id == activeWorkspace }

  val active: TerminalId? get() = currentWorkspace?.activeTerminal

  fun isShown(tab: TabId): Boolean = currentWorkspace?.activeTab == tab

  fun workspaceOf(tab: TabId): Workspace? = workspaces.firstOrNull { workspace -> workspace.tabs.any { it.id == tab } }

  fun workspaceName(workspace: Workspace): String {
    val info = terminals[workspace.tabs.first().terminal]
    return info?.directory?.let(::directoryName)?.let(::visibleText)?.ifBlank { null }
      ?: info?.title?.let(::visibleText)?.ifBlank { null }
      ?: "Workspace ${workspaces.indexOf(workspace) + 1}"
  }

  // Claude Code's native build runs as a file named after its version, so its process name reads "2.1.332" and changes with every update.
  fun tabName(workspace: Workspace, tab: Tab): String {
    val info = terminals[tab.terminal]
    return info?.runningAgent?.label ?: info?.process?.let(::visibleText)?.ifBlank { null } ?: "Tab ${workspace.tabs.indexOf(tab) + 1}"
  }

  // The app's name rather than the first row's when a tab reports several agents: rows reorder by urgency, so the label would jump between them.
  fun tabLabel(workspace: Workspace, tab: Tab): TabLabel {
    val info = terminals[tab.terminal]
    val agent = info?.runningAgent ?: return TabLabel.Program(tabName(workspace, tab))
    val rows = info.agent.agents(info.title, directoryName(info.directory))
    return TabLabel.Agent(agent.id, rows.singleOrNull()?.name ?: agent.label)
  }

  val agentGroups: List<AgentGroup>
    get() = workspaces
      .mapNotNull { workspace ->
        val agents = workspace.tabs.flatMap { tab ->
          val info = terminals[tab.terminal]
          info?.agent?.agents(info.title, directoryName(info.directory)).orEmpty().map { TabAgent(tab.id, it) }
        }
        if (agents.isEmpty()) null else AgentGroup(workspace.id, workspaceName(workspace), agents)
      }
      .sortedBy { group -> group.agents.minOf { it.row.urgency } }
}

data class PendingPaste(val id: TerminalId, val text: String)

data class PendingClose(val tab: TabId)
