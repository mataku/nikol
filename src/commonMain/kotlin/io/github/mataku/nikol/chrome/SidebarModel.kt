package io.github.mataku.nikol.chrome

import io.github.mataku.nikol.agent.AgentMark
import io.github.mataku.nikol.agent.AgentRow
import io.github.mataku.nikol.state.AgentGroup
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.state.agentGroups
import io.github.mataku.nikol.state.isShown
import io.github.mataku.nikol.state.workspaceName

data class SidebarModel(val workspaces: List<WorkspaceRow>, val agents: List<AgentLine>, val anyWorking: Boolean)

data class WorkspaceRow(val id: WorkspaceId, val name: String, val active: Boolean, val renaming: Boolean = false)

sealed interface AgentLine {
  val select: Command

  data class Group(val workspace: WorkspaceId, val name: String) : AgentLine {
    override val select: Command get() = Command.SelectWorkspace(workspace)
  }

  // Not the whole AgentRow: its progress and its children are not drawn on this line, and a change to them would redraw it.
  data class Agent(
    val tab: TabId,
    val name: String,
    val app: String,
    val mark: AgentMark,
    val message: String,
    val depth: Int,
    val shown: Boolean,
    val joinsAbove: Boolean = false,
    val joinsBelow: Boolean = false,
    val idleSince: Long? = null,
  ) : AgentLine {
    override val select: Command get() = Command.SelectTab(tab)
  }
}

fun AppState.sidebarModel(): SidebarModel {
  val groups = agentGroups
  return SidebarModel(
    workspaces = workspaces.map { WorkspaceRow(it.id, workspaceName(it), it.id == activeWorkspace, it.id == overlays.renamingWorkspace) },
    agents = agentLines(groups, ::isShown),
    anyWorking = groups.any { group -> group.agents.any { it.isWorking } },
  )
}

fun agentLines(groups: List<AgentGroup>, isShown: (TabId) -> Boolean): List<AgentLine> = joined(buildList {
  fun add(tab: TabId, row: AgentRow, depth: Int) {
    val idleSince = if (row.mark == AgentMark.WORKING) null else row.stateSince
    add(AgentLine.Agent(tab, row.name, row.app, row.mark, row.message, depth, isShown(tab), idleSince = idleSince))
    row.children.forEach { add(tab, it, depth + 1) }
  }
  for (group in groups) {
    add(AgentLine.Group(group.workspace, group.name))
    for (agent in group.agents) {
      add(agent.tab, agent.row, 0)
      agent.workers.forEach { add(it.tab, it.row, 1) }
    }
  }
})

private fun joined(lines: List<AgentLine>): List<AgentLine> = lines.mapIndexed { index, line ->
  if (line !is AgentLine.Agent || !line.shown) return@mapIndexed line
  fun shownAt(at: Int) = (lines.getOrNull(at) as? AgentLine.Agent)?.shown == true
  line.copy(joinsAbove = shownAt(index - 1), joinsBelow = shownAt(index + 1))
}
