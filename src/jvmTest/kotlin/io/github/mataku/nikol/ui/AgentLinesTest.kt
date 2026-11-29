package io.github.mataku.nikol.ui

import io.github.mataku.nikol.agent.AgentMark
import io.github.mataku.nikol.agent.AgentRow
import io.github.mataku.nikol.state.AgentGroup
import io.github.mataku.nikol.state.TabAgent
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.WorkspaceId
import kotlin.test.Test
import kotlin.test.assertEquals

class AgentLinesTest {
  private fun row(name: String, vararg children: AgentRow) = AgentRow(name, name, "claude", AgentMark.IDLE, "", null, children.toList())

  @Test
  fun anAgentItsSubagentsAndItsShownWorkerAreHighlightedAsOneShape() {
    val entry = TabAgent(TabId(1), row("entry", row("helper")), listOf(TabAgent(TabId(2), row("worker")), TabAgent(TabId(3), row("other"))))
    val lines = agentLines(listOf(AgentGroup(WorkspaceId(1), "app", listOf(entry))), isShown = { it == TabId(1) || it == TabId(2) })
      .filterIsInstance<AgentLine.Agent>()
    assertEquals(
      listOf(
        Triple("entry", false, true),
        Triple("helper", true, true),
        Triple("worker", true, false),
        Triple("other", false, false),
      ),
      lines.map { Triple(it.row.name, it.joinsAbove, it.joinsBelow) },
    )
  }

  @Test
  fun aLineThatIsNotShownJoinsNothing() {
    val first = TabAgent(TabId(1), row("first"))
    val second = TabAgent(TabId(2), row("second"))
    val lines = agentLines(listOf(AgentGroup(WorkspaceId(1), "app", listOf(first, second))), isShown = { it == TabId(2) })
      .filterIsInstance<AgentLine.Agent>()
    assertEquals(listOf(false to false, false to false), lines.map { it.joinsAbove to it.joinsBelow })
  }
}
