package io.github.mataku.nikol.chrome

import io.github.mataku.nikol.agent.AgentMark
import io.github.mataku.nikol.agent.AgentRow
import io.github.mataku.nikol.delegation.RunId
import io.github.mataku.nikol.state.AgentGroup
import io.github.mataku.nikol.state.Command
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
      lines.map { Triple(it.name, it.joinsAbove, it.joinsBelow) },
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

  @Test
  fun aLineCountsItsAgeOnlyWhileTheAgentIsNotWorking() {
    val idle = AgentRow("idle", "idle", "claude", AgentMark.IDLE_UNREAD, "", null, emptyList(), stateSince = 1_000)
    val working = AgentRow("working", "working", "claude", AgentMark.WORKING, "", null, emptyList(), stateSince = 2_000)
    val group = AgentGroup(WorkspaceId(1), "app", listOf(TabAgent(TabId(1), idle), TabAgent(TabId(2), working)))
    val lines = agentLines(listOf(group), isShown = { false }).filterIsInstance<AgentLine.Agent>()
    assertEquals(listOf(1_000L, null), lines.map { it.idleSince })
  }

  @Test
  fun aCallerWithIdleWorkersOffersToCloseThemAndEachWorkerOffersToCloseItself() {
    val entry = TabAgent(TabId(1), row("entry", row("helper")), listOf(TabAgent(TabId(2), row("worker", row("sub")))))
    val lines = agentLines(listOf(AgentGroup(WorkspaceId(1), "app", listOf(entry))), isShown = { false }, idleWorkers = { listOf(RunId(7)) })
      .filterIsInstance<AgentLine.Agent>()
    assertEquals(
      listOf(
        "entry" to listOf(MenuAction("Close Idle Workers", Command.CloseRuns(listOf(RunId(7))))),
        "helper" to emptyList(),
        "worker" to listOf(MenuAction("Close", Command.CloseTab(TabId(2)))),
        "sub" to emptyList(),
      ),
      lines.map { it.name to it.menu },
    )
  }

  @Test
  fun aCallerWithoutIdleWorkersOffersNothing() {
    val entry = TabAgent(TabId(1), row("entry"), listOf(TabAgent(TabId(2), row("worker"))))
    val lines = agentLines(listOf(AgentGroup(WorkspaceId(1), "app", listOf(entry))), isShown = { false }, idleWorkers = { emptyList() })
      .filterIsInstance<AgentLine.Agent>()
    assertEquals(emptyList(), lines.first().menu)
  }

  @Test
  fun everyLineHasItsOwnKeyThatFollowsItsRow() {
    val entry = TabAgent(TabId(1), row("entry", row("helper")), listOf(TabAgent(TabId(2), row("worker"))))
    val twice = TabAgent(TabId(1), row("entry"))
    val lines = agentLines(listOf(AgentGroup(WorkspaceId(1), "app", listOf(entry, twice))), isShown = { false })
    assertEquals(lines.size, lines.map { it.key }.toSet().size)
    val again = agentLines(listOf(AgentGroup(WorkspaceId(2), "other", emptyList()), AgentGroup(WorkspaceId(1), "app", listOf(entry))), isShown = { false })
    assertEquals(lines.take(4).map { it.key }, again.drop(1).map { it.key })
  }
}
