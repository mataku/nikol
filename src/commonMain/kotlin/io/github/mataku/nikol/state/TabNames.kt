package io.github.mataku.nikol.state

import io.github.mataku.nikol.terminal.directoryName
import io.github.mataku.nikol.terminal.titleTopic
import io.github.mataku.nikol.terminal.visibleText

sealed interface TabLabel {
  val name: String

  data class Agent(val app: String, override val name: String) : TabLabel

  data class Program(override val name: String) : TabLabel
}

/** The tabs the tab bar shows. */
fun AppState.barTabs(workspace: Workspace): List<Tab> = workspace.tabs.filter { it.id !in workerTabs }

fun AppState.workspaceOf(tab: TabId): Workspace? = workspaces.firstOrNull { workspace -> workspace.tabs.any { it.id == tab } }

fun AppState.workspaceName(workspace: Workspace): String = workspace.name ?: automaticWorkspaceName(workspace)

fun AppState.automaticWorkspaceName(workspace: Workspace): String {
  val info = terminals[workspace.tabs.first().terminal]
  return info?.directory?.let(::directoryName)?.let(::visibleText)?.ifBlank { null }
    ?: info?.title?.let(::titleTopic)?.ifBlank { null }
    ?: "Workspace ${workspaces.indexOf(workspace) + 1}"
}

// Claude Code's native build runs as a file named after its version, so its process name reads "2.1.332" and changes with every update.
fun AppState.tabName(workspace: Workspace, tab: Tab): String {
  val info = terminals[tab.terminal]
  return info?.runningAgent?.label ?: info?.process?.let(::visibleText)?.ifBlank { null } ?: "Tab ${(barNumbers[tab.id] ?: workspace.tabs.indexOf(tab)) + 1}"
}

// The app's name rather than the first row's when a tab reports several agents: rows reorder by urgency, so the label would jump between them.
fun AppState.tabLabel(workspace: Workspace, tab: Tab): TabLabel {
  val info = terminals[tab.terminal]
  val agent = info?.runningAgent ?: return TabLabel.Program(tabName(workspace, tab))
  val rows = info.agent.agents(info.title, directoryName(info.directory))
  return TabLabel.Agent(agent.id, rows.singleOrNull()?.name ?: agent.label)
}
