package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.terminal.directoryName
import io.github.mataku.nikol.app.terminal.singleLine
import io.github.mataku.nikol.app.terminal.titleTopic
import io.github.mataku.nikol.lens.core.visibleText

sealed interface TabLabel {
  val name: String

  data class Agent(val app: String, override val name: String) : TabLabel

  data class Program(override val name: String) : TabLabel
}

/** The tabs the tab bar shows. */
fun AppState.barTabs(workspace: Workspace): List<Tab> = workspace.tabs.filter { it.id !in workerTabs }

fun AppState.workspaceOf(tab: TabId): Workspace? = workspaces.firstOrNull { workspace -> workspace.tabs.any { it.id == tab } }

fun AppState.workspaceName(workspace: Workspace): String = workspaceName(workspace, workspaces.indexOf(workspace))

/** [index] is [workspace]'s place in [AppState.workspaces], for callers that go over all of them, which would otherwise look each one up. */
fun AppState.workspaceName(workspace: Workspace, index: Int): String = projectOf(workspace)?.title ?: workspace.name ?: automaticWorkspaceName(workspace, index)

fun AppState.automaticWorkspaceName(workspace: Workspace): String = automaticWorkspaceName(workspace, workspaces.indexOf(workspace))

// OSC 7 is percent-decoded, so the directory's name can hold control characters as well as format ones.
fun AppState.automaticWorkspaceName(workspace: Workspace, index: Int): String {
  val info = terminals[workspace.tabs.first().terminal]
  return info?.directory?.let { singleLine(directoryName(it), WORKSPACE_NAME_LIMIT) }
    ?: info?.title?.let(::titleTopic)?.ifBlank { null }
    ?: "Workspace ${index + 1}"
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
  val rows = info.agentRows()
  return TabLabel.Agent(agent.id, rows.singleOrNull()?.name ?: agent.label)
}
