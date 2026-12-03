package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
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
class SidebarMarkTest {
  private fun withAgent(state: State): AppState {
    val status = ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "")
    return AppState(
      terminals = mapOf(TerminalId(1) to TerminalInfo("~/src", agent = AgentRecords().report(status, 0))),
      workspaces = listOf(Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1))), TabId(1))),
      activeWorkspace = WorkspaceId(1),
    )
  }

  @Test
  fun theWorkingRingFillsTheWiderSlot() = runComposeUiTest {
    setContent { Sidebar(withAgent(State.WORKING).sidebarModel(), Theme.DEFAULT, {}, Modifier.fillMaxSize()) }
    onNodeWithTag("agent-mark").assertWidthIsEqualTo(12.dp).assertHeightIsEqualTo(12.dp)
    onNodeWithTag("agent-mark-ring").assertWidthIsEqualTo(12.dp)
  }

  @Test
  fun aDotKeepsItsSizeInASlotAsWideAsTheRing() = runComposeUiTest {
    setContent { Sidebar(withAgent(State.BLOCKED).sidebarModel(), Theme.DEFAULT, {}, Modifier.fillMaxSize()) }
    onNodeWithTag("agent-mark").assertWidthIsEqualTo(12.dp)
    onNodeWithTag("agent-mark-dot").assertWidthIsEqualTo(8.dp).assertHeightIsEqualTo(8.dp)
  }
}
