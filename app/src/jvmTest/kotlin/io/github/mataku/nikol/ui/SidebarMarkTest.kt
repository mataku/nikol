package io.github.mataku.nikol.ui

import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.mod.ModNode
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Tab
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.Workspace
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.terminal.ProgramStatus.State
import kotlin.test.Test
import kotlin.test.assertEquals

class SidebarMarkTest {
  private fun withAgent(state: State): AppState {
    val status = ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "")
    return AppState(
      terminals = mapOf(TerminalId(1) to TerminalInfo("~/src", agent = AgentRecords().report(status, 0))),
      workspaces = listOf(Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1))), TabId(1))),
      activeWorkspace = WorkspaceId(1),
    )
  }

  // The mark ends the agent's row; every mark takes the same 12dp, so that the name and the age do not shift when an agent starts or stops working.
  private fun markOf(state: State): ModNode = BundledSidebar(withAgent(state)).use { sidebar ->
    val row = nodes(sidebar.tree!!).filterIsInstance<ModNode.Row>().single { row -> row.children.any { it is ModNode.AgentIcon } }
    row.children.last()
  }

  private fun nodes(node: ModNode): List<ModNode> = listOf(node) + when (node) {
    is ModNode.Column -> node.children.flatMap(::nodes)
    is ModNode.Row -> node.children.flatMap(::nodes)
    is ModNode.Scroll -> node.children.flatMap(::nodes)
    is ModNode.Button -> node.children.flatMap(::nodes)
    else -> emptyList()
  }

  @Test
  fun theWorkingRingFillsTheSlot() {
    assertEquals(ModNode.Spinner(12, track = "status.pending", stroke = 0.22), markOf(State.WORKING))
  }

  @Test
  fun aDotKeepsItsSizeInASlotAsWideAsTheRing() {
    assertEquals(ModNode.Row(listOf(ModNode.Dot("status.blocked", 8)), paddingX = 2), markOf(State.BLOCKED))
  }

  @Test
  fun anIdleAgentLeavesTheSlotEmpty() {
    assertEquals(ModNode.Spacer(12), markOf(State.IDLE))
  }
}
