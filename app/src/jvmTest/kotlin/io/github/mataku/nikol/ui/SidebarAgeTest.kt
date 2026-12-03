package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.chrome.sidebarModel
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Tab
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.Workspace
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.terminal.ProgramStatus.State
import io.github.mataku.nikol.terminal.Theme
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
    setContent { Sidebar(withAgent(State.DONE, stateSince = 0).sidebarModel(), Theme.DEFAULT, {}, Modifier.fillMaxSize(), wallClock = { 5 * minute + 10_000 }) }
    onNodeWithTag("agent-age").assertTextEquals("5m")
  }

  @Test
  fun aWorkingAgentShowsNoAge() = runComposeUiTest {
    setContent { Sidebar(withAgent(State.WORKING, stateSince = 0).sidebarModel(), Theme.DEFAULT, {}, Modifier.fillMaxSize(), wallClock = { 5 * minute }) }
    onAllNodesWithTag("agent-age").assertCountEquals(0)
  }

  @Test
  fun anAgeUnderAMinuteShowsNothing() = runComposeUiTest {
    setContent { Sidebar(withAgent(State.DONE, stateSince = 0).sidebarModel(), Theme.DEFAULT, {}, Modifier.fillMaxSize(), wallClock = { 59_000 }) }
    onAllNodesWithTag("agent-age").assertCountEquals(0)
  }
}
