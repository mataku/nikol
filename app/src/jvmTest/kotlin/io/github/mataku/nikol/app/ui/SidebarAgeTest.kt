package io.github.mataku.nikol.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.lens.runtime.ui.LocalLensClock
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

@OptIn(ExperimentalTestApi::class)
class SidebarAgeTest {
  private val minute = 60_000L

  private fun withAgent(state: State, stateSince: Long): AppState {
    val status = ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "")
    return AppState(
      terminals = mapOf(TerminalId(1) to TerminalInfo("~/src", agent = AgentRecords().report(status, 0, at = stateSince))),
      workspaces = listOf(Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1))), TabId(1))),
      activeWorkspace = WorkspaceId(1),
    )
  }

  @Test
  fun anAgentThatStoppedShowsHowLongAgo() = runComposeUiTest {
    BundledSidebar(withAgent(State.DONE, stateSince = 0)).use { sidebar ->
      setContent { CompositionLocalProvider(LocalLensClock provides { 5 * minute + 10_000 }) { sidebar.View() } }
      onNodeWithText("5m").assertExists()
    }
  }

  @Test
  fun aWorkingAgentShowsNoAge() = runComposeUiTest {
    BundledSidebar(withAgent(State.WORKING, stateSince = 0)).use { sidebar ->
      setContent { CompositionLocalProvider(LocalLensClock provides { 5 * minute }) { sidebar.View() } }
      onAllNodesWithText("5m").assertCountEquals(0)
    }
  }
}
