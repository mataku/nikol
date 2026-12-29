package io.github.mataku.nikol.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.lens.runtime.ui.LocalLensClock
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SidebarLayout
import io.github.mataku.nikol.settings.core.SidebarSettings
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
    val sidebar = BundledSidebar(state) { commands += it }
    setContent { CompositionLocalProvider(LocalLensClock provides { 5 * minute }) { sidebar.View() } }
    onNodeWithText("Workspaces").assertExists()
    onNodeWithText("Agents").assertDoesNotExist()
    onNodeWithText("website").assertExists()
    onNodeWithText("dotfiles").assertExists()
    onNodeWithText("5m").assertExists()
    onNodeWithText("Landing page").performClick()
    onNodeWithText("dotfiles").performClick()
    assertEquals(listOf<Command>(Command.SelectTab(TabId(1)), Command.SelectWorkspace(WorkspaceId(2))), commands)
    sidebar.close()
  }

  @Test
  fun everyWorkspaceIsBoldAndTheOnesNotActiveAreFaded() = runComposeUiTest {
    val sidebar = BundledSidebar(state)
    setContent { sidebar.View() }
    assertEquals(FontWeight.SemiBold, styleOf("dotfiles").fontWeight)
    assertEquals(FontWeight.SemiBold, styleOf("website").fontWeight)
    assertTrue(styleOf("website").color.alpha < styleOf("dotfiles").color.alpha, "the workspace not active is not faded")
    sidebar.close()
  }

  private fun ComposeUiTest.styleOf(text: String): TextStyle {
    val results = ArrayList<TextLayoutResult>()
    val _ = onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
    return results.single().layoutInput.style
  }
}
