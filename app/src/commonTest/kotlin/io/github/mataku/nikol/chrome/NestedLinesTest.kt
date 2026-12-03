package io.github.mataku.nikol.chrome

import io.github.mataku.nikol.agent.AgentMark
import io.github.mataku.nikol.agent.AgentRow
import io.github.mataku.nikol.state.AgentGroup
import io.github.mataku.nikol.state.TabAgent
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.WorkspaceId
import kotlin.test.Test
import kotlin.test.assertEquals

class NestedLinesTest {
  private fun row(name: String, vararg children: AgentRow) = AgentRow(name, name, "claude", AgentMark.IDLE, "", null, children.toList())

  private fun workspace(id: Int, name: String) = WorkspaceRow(WorkspaceId(id), name, active = false)

  private fun names(lines: List<SidebarLine>) = lines.map {
    when (it) {
      is SidebarLine.Workspace -> it.row.name
      is SidebarLine.Agent -> "  ".repeat(it.line.depth + 1) + it.line.name
    }
  }

  @Test
  fun agentsFollowTheirWorkspaceInTheOrderOfTheWorkspaces() {
    val groups = listOf(
      AgentGroup(WorkspaceId(2), "website", listOf(TabAgent(TabId(3), row("landing")))),
      AgentGroup(WorkspaceId(1), "nikol", listOf(TabAgent(TabId(1), row("orchestrate")), TabAgent(TabId(2), row("review")))),
    )
    val workspaces = listOf(workspace(1, "nikol"), workspace(2, "website"), workspace(3, "dotfiles"))
    val lines = nestedLines(workspaces, agentLines(groups, isShown = { false }))
    assertEquals(listOf("nikol", "  orchestrate", "  review", "website", "  landing", "dotfiles"), names(lines))
  }

  @Test
  fun workersAndSubagentsSitOneStepDeeperThanTheirCaller() {
    val entry = TabAgent(TabId(1), row("orchestrate", row("helper")), listOf(TabAgent(TabId(2), row("implement"))))
    val lines = nestedLines(listOf(workspace(1, "nikol")), agentLines(listOf(AgentGroup(WorkspaceId(1), "nikol", listOf(entry))), isShown = { false }))
    assertEquals(listOf("nikol", "  orchestrate", "    helper", "    implement"), names(lines))
  }

  @Test
  fun aShownAgentJoinsOnlyLinesOfItsOwnWorkspace() {
    val groups = listOf(
      AgentGroup(WorkspaceId(1), "nikol", listOf(TabAgent(TabId(1), row("first")))),
      AgentGroup(WorkspaceId(2), "website", listOf(TabAgent(TabId(2), row("second")))),
    )
    val lines = nestedLines(listOf(workspace(1, "nikol"), workspace(2, "website")), agentLines(groups, isShown = { true }))
    assertEquals(listOf(false to false, false to false), lines.filterIsInstance<SidebarLine.Agent>().map { it.line.joinsAbove to it.line.joinsBelow })
  }

  @Test
  fun everyLineHasItsOwnKey() {
    val groups = listOf(
      AgentGroup(WorkspaceId(1), "nikol", listOf(TabAgent(TabId(1), row("entry")), TabAgent(TabId(1), row("entry")))),
      AgentGroup(WorkspaceId(2), "website", listOf(TabAgent(TabId(2), row("entry")))),
    )
    val lines = nestedLines(listOf(workspace(1, "nikol"), workspace(2, "website")), agentLines(groups, isShown = { false }))
    assertEquals(lines.size, lines.map { it.key }.toSet().size)
  }
}
