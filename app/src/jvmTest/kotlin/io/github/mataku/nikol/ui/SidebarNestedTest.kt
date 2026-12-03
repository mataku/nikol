package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.chrome.sidebarModel
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SidebarLayout
import io.github.mataku.nikol.settings.SidebarSettings
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.Tab
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.Workspace
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.terminal.Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SidebarNestedTest {
  private val minute = 60_000L

  private val state = AppState(
    terminals = mapOf(
      TerminalId(1) to TerminalInfo(
        "~/src/website",
        agent = AgentRecords().report(ProgramStatus(ProgramStatus.State.DONE, ProgramStatus.Kind.NONE, null, "", "claude-code", "Landing page", ""), 0, at = 0),
      ),
      TerminalId(2) to TerminalInfo("~/src/dotfiles"),
    ),
    workspaces = listOf(
      Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1))), TabId(1), name = "website"),
      Workspace(WorkspaceId(2), listOf(Tab(TabId(2), TerminalId(2))), TabId(2), name = "dotfiles"),
    ),
    activeWorkspace = WorkspaceId(2),
    settings = Settings(sidebar = SidebarSettings(SidebarLayout.NESTED)),
  )

  @Test
  fun theAgentsShowUnderTheirWorkspaceWithoutAnAgentsList() = runComposeUiTest {
    val commands = ArrayList<Command>()
    setContent { Sidebar(state.sidebarModel(), Theme.DEFAULT, { commands += it }, Modifier.fillMaxSize(), wallClock = { 5 * minute }) }
    onNodeWithText("Workspaces").assertExists()
    onNodeWithText("Agents").assertDoesNotExist()
    onNodeWithText("website").assertExists()
    onNodeWithText("dotfiles").assertExists()
    onNodeWithTag("agent-age").assertTextEquals("5m")
    onNodeWithText("Landing page").performClick()
    onNodeWithText("dotfiles").performClick()
    assertEquals(listOf<Command>(Command.SelectTab(TabId(1)), Command.SelectWorkspace(WorkspaceId(2))), commands)
  }

  @Test
  fun theActiveWorkspaceIsBoldRatherThanFilled() = runComposeUiTest {
    setContent { Sidebar(state.sidebarModel(), Theme.DEFAULT, {}, Modifier.fillMaxSize(), wallClock = { 5 * minute }) }
    assertEquals(FontWeight.SemiBold, weightOf("dotfiles"))
    assertEquals(null, weightOf("website"))
  }

  private fun ComposeUiTest.weightOf(text: String): FontWeight? {
    val results = ArrayList<TextLayoutResult>()
    val _ = onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
    return results.single().layoutInput.style.fontWeight
  }
}
