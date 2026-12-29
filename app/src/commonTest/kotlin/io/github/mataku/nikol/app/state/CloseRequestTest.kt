package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals

class CloseRequestTest {
  private val running = AgentRecords().report(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""), 0)

  // Workspace 1 holds tabs 1 and 2, workspace 2 holds tab 3, and each tab has the terminal of its number.
  private val state = AppState(
    terminals = (1..3).associate { TerminalId(it) to TerminalInfo() },
    workspaces = listOf(
      Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1)), Tab(TabId(2), TerminalId(2))), TabId(1)),
      Workspace(WorkspaceId(2), listOf(Tab(TabId(3), TerminalId(3))), TabId(3)),
    ),
    activeWorkspace = WorkspaceId(1),
  )

  @Test
  fun aTabWithARunningAgentAsksBeforeItCloses() {
    val agent = state.copy(terminals = state.terminals + (TerminalId(2) to TerminalInfo(agent = running)))
    assertEquals(CloseRequest.Ask(TabId(2)), agent.closeRequest(TabId(2)))
    assertEquals(CloseRequest.Close(TabId(1)), agent.closeRequest(TabId(1)))
  }

  @Test
  fun aCloseIsIgnoredWhileAnotherWaitsForAnAnswerOrWithoutATab() {
    assertEquals(CloseRequest.Ignored, state.withOverlays { it.copy(pendingClose = PendingClose(TabId(2))) }.closeRequest(TabId(1)))
    assertEquals(CloseRequest.Ignored, state.closeRequest(null))
    assertEquals(CloseRequest.Ignored, state.closeRequest(TabId(9)))
  }

  @Test
  fun theConfirmationOfATabWithoutPanesNamesTheTabAlone() {
    val agent = state.copy(terminals = state.terminals + (TerminalId(2) to TerminalInfo(title = "build", agent = running)))
    val ask = agent.closeAsk(PendingClose(TabId(2)))!!
    assertEquals(CloseAsk(TabId(2), "Tab 2", workers = 0, pane = false, otherPanes = 0, agentPanes = 1), ask)
    assertEquals(null, state.closeAsk(PendingClose(TabId(9))))
  }
}
