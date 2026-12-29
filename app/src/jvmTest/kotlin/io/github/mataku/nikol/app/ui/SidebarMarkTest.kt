package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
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
  private fun markOf(state: State): LensNode = BundledSidebar(withAgent(state)).use { sidebar ->
    val row = nodes(sidebar.tree!!).filterIsInstance<LensNode.Row>().single { row -> row.children.any { it is LensNode.AgentIcon } }
    row.children.last()
  }

  private fun nodes(node: LensNode): List<LensNode> = listOf(node) + when (node) {
    is LensNode.Column -> node.children.flatMap(::nodes)
    is LensNode.Row -> node.children.flatMap(::nodes)
    is LensNode.Scroll -> node.children.flatMap(::nodes)
    is LensNode.Button -> node.children.flatMap(::nodes)
    else -> emptyList()
  }

  @Test
  fun theWorkingRingFillsTheSlot() {
    assertEquals(LensNode.Spinner(12, track = "status.pending", stroke = 0.22), markOf(State.WORKING))
  }

  @Test
  fun aDotKeepsItsSizeInASlotAsWideAsTheRing() {
    assertEquals(LensNode.Row(listOf(LensNode.Dot("status.blocked", 8)), paddingX = 2), markOf(State.BLOCKED))
  }

  @Test
  fun anIdleAgentLeavesTheSlotEmpty() {
    assertEquals(LensNode.Spacer(12), markOf(State.IDLE))
  }
}
