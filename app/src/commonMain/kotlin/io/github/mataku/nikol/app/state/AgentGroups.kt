package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.agent.AgentMark
import io.github.mataku.nikol.app.agent.AgentRow
import io.github.mataku.nikol.app.persist.AgentApp
import io.github.mataku.nikol.lens.core.visibleText

data class TabAgent(val tab: TabId, val row: AgentRow, val workers: List<TabAgent> = emptyList()) {
  val urgency: AgentMark get() = (workers.map { it.urgency } + row.urgency).min()

  val isWorking: Boolean get() = row.isWorking || workers.any { it.isWorking }
}

data class AgentGroup(val workspace: WorkspaceId, val name: String, val agents: List<TabAgent>)

fun AppState.isShown(tab: TabId): Boolean = tab in shownTabs()

/** The tabs on screen: every pane of the tab shown and the worker shown over it. */
fun AppState.shownTabs(): Set<TabId> = (shownPanes + listOfNotNull(shownWorkerTab?.id)).toHashSet()

fun AppState.workerTitle(workspace: Workspace, worker: Tab): String {
  val caller = runs.values.firstOrNull { it.tab == worker.id }?.caller?.let { id -> workspace.tabs.firstOrNull { it.id == id } }
  val name = visibleText(rows(worker.terminal).firstOrNull()?.name ?: tabName(workspace, worker))
  return if (caller == null) name else "$name — started by ${visibleText(rows(caller.terminal).firstOrNull()?.name ?: tabName(workspace, caller))}"
}

val AppState.agentGroups: List<AgentGroup>
  get() = workspaces
    .mapIndexedNotNull { index, workspace ->
      val agents = workspace.tabs.filter { it.id !in workerTabs }.flatMap { tabAgents(workspace, it) }
      if (agents.isEmpty()) null else AgentGroup(workspace.id, workspaceName(workspace, index), agents)
    }
    .sortedBy { group -> group.agents.minOf { it.urgency } }

private fun AppState.rows(terminal: TerminalId): List<AgentRow> =
  terminals[terminal]?.agentRows().orEmpty()

// A worker that stops before its first report, at a trust or permission prompt, is the one the user most needs to reach, so it gets a line without one.
private fun AppState.tabAgents(workspace: Workspace, tab: Tab): List<TabAgent> {
  val started = workers[tab.id].orEmpty().flatMap { run ->
    rows(run.terminal).ifEmpty { listOf(placeholderRow(AgentApp.of(run.agent)?.label ?: visibleText(run.agent), run.agent)) }.map { TabAgent(run.tab, it) }
  }
  val own = rows(tab.terminal).ifEmpty {
    if (started.isEmpty()) return emptyList()
    listOf(placeholderRow(tabName(workspace, tab), terminals[tab.terminal]?.runningAgent?.id.orEmpty()))
  }
  return own.mapIndexed { index, row -> TabAgent(tab.id, row, if (index == 0) started else emptyList()) }
}

private fun placeholderRow(name: String, app: String) = AgentRow("", name, app, AgentMark.IDLE, "", null, emptyList())
