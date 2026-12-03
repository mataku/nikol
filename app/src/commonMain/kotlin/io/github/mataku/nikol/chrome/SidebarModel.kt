package io.github.mataku.nikol.chrome

import io.github.mataku.nikol.agent.AgentMark
import io.github.mataku.nikol.agent.AgentRow
import io.github.mataku.nikol.delegation.RunId
import io.github.mataku.nikol.settings.SidebarLayout
import io.github.mataku.nikol.state.AgentGroup
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.state.agentGroups
import io.github.mataku.nikol.state.idleWorkersOf
import io.github.mataku.nikol.state.shownTabs
import io.github.mataku.nikol.state.workspaceName

// Only the lines of the layout in use are built: the model is rebuilt on every change of the state.
data class SidebarModel(
  val workspaces: List<WorkspaceRow>,
  val agents: List<AgentLine>,
  val anyWorking: Boolean,
  val layout: SidebarLayout = SidebarLayout.SPLIT,
  val lines: List<SidebarLine> = emptyList(),
)

data class WorkspaceRow(val id: WorkspaceId, val name: String, val active: Boolean, val renaming: Boolean = false)

sealed interface AgentLine {
  val select: Command

  /** Tells the line apart from every other line of the list, so that a line keeps its place in the list's state when groups are reordered. */
  val key: String

  data class Group(val workspace: WorkspaceId, val name: String) : AgentLine {
    override val select: Command get() = Command.SelectWorkspace(workspace)
    override val key: String get() = "group:${workspace.value}"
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
    val menu: List<MenuAction> = emptyList(),
    override val key: String = "agent:${tab.value}",
  ) : AgentLine {
    override val select: Command get() = Command.SelectTab(tab)
  }
}

sealed interface SidebarLine {
  val key: String

  data class Workspace(val row: WorkspaceRow) : SidebarLine {
    override val key: String get() = "workspace:${row.id.value}"
  }

  data class Agent(val line: AgentLine.Agent) : SidebarLine {
    override val key: String get() = line.key
  }
}

data class MenuAction(val label: String, val command: Command)

fun AppState.sidebarModel(): SidebarModel {
  val groups = agentGroups
  val shown = shownTabs()
  val rows = workspaces.map { WorkspaceRow(it.id, workspaceName(it), it.id == activeWorkspace, it.id == overlays.renamingWorkspace) }
  val agents = agentLines(groups, { it in shown }, ::idleWorkersOf)
  val anyWorking = groups.any { group -> group.agents.any { it.isWorking } }
  return when (val layout = settings.sidebar.layout) {
    SidebarLayout.SPLIT -> SidebarModel(rows, agents, anyWorking, layout)
    SidebarLayout.NESTED -> SidebarModel(emptyList(), emptyList(), anyWorking, layout, nestedLines(rows, agents))
  }
}

// Takes the lines agentLines built for all groups rather than building them per workspace: keys made unique per group could repeat across groups.
fun nestedLines(workspaces: List<WorkspaceRow>, agents: List<AgentLine>): List<SidebarLine> {
  val byWorkspace = HashMap<WorkspaceId, MutableList<AgentLine.Agent>>()
  var group: MutableList<AgentLine.Agent>? = null
  for (line in agents) {
    when (line) {
      is AgentLine.Group -> group = byWorkspace.getOrPut(line.workspace) { ArrayList() }
      is AgentLine.Agent -> group?.add(line)
    }
  }
  return buildList {
    for (workspace in workspaces) {
      add(SidebarLine.Workspace(workspace))
      byWorkspace[workspace.id]?.forEach { add(SidebarLine.Agent(it)) }
    }
  }
}

fun agentLines(
  groups: List<AgentGroup>,
  isShown: (TabId) -> Boolean,
  idleWorkers: (TabId) -> List<RunId> = { emptyList() },
): List<AgentLine> = joined(buildList {
  fun add(tab: TabId, row: AgentRow, depth: Int, menu: List<MenuAction> = emptyList()) {
    val idleSince = if (row.mark == AgentMark.WORKING) null else row.stateSince
    add(AgentLine.Agent(tab, row.name, row.app, row.mark, row.message, depth, isShown(tab), idleSince = idleSince, menu = menu, key = "agent:${tab.value}:${row.id}"))
    row.children.forEach { add(tab, it, depth + 1) }
  }
  for (group in groups) {
    add(AgentLine.Group(group.workspace, group.name))
    for (agent in group.agents) {
      val idle = if (agent.workers.isEmpty()) emptyList() else idleWorkers(agent.tab)
      add(agent.tab, agent.row, 0, if (idle.isEmpty()) emptyList() else listOf(MenuAction("Close Idle Workers", Command.CloseRuns(idle))))
      agent.workers.forEach { add(it.tab, it.row, 1, listOf(MenuAction("Close", Command.CloseTab(it.tab)))) }
    }
  }
})

// A key that repeats would make the list throw, so a repeat gets its position added.
private fun joined(lines: List<AgentLine>): List<AgentLine> {
  val keys = HashSet<String>()
  return lines.mapIndexed { index, line -> joinedLine(lines, index, line).let { if (keys.add(it.key) || it !is AgentLine.Agent) it else it.copy(key = "${it.key}#$index") } }
}

private fun joinedLine(lines: List<AgentLine>, index: Int, line: AgentLine): AgentLine {
  if (line !is AgentLine.Agent || !line.shown) return line
  fun shownAt(at: Int) = (lines.getOrNull(at) as? AgentLine.Agent)?.shown == true
  return line.copy(joinsAbove = shownAt(index - 1), joinsBelow = shownAt(index + 1))
}
