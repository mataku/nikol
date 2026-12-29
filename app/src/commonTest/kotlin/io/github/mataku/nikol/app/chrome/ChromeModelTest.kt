package io.github.mataku.nikol.app.chrome

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Floating
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TabLabel
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.app.state.withOverlays
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChromeModelTest {
  private fun working(title: String) = TerminalInfo(
    title = title,
    process = "claude",
    foregroundIsShell = false,
    agent = AgentRecords().report(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""), 0),
  )

  // Workspace 1 holds tabs 1 and 2, workspace 2 holds tab 3, and each tab has the terminal of its number.
  private val state = AppState(
    terminals = mapOf(
      TerminalId(1) to working("✳ Fix the login bug"),
      TerminalId(2) to TerminalInfo(process = "fish"),
      TerminalId(3) to TerminalInfo(process = "vim"),
    ),
    workspaces = listOf(
      Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1)), Tab(TabId(2), TerminalId(2))), TabId(1)),
      Workspace(WorkspaceId(2), listOf(Tab(TabId(3), TerminalId(3))), TabId(3)),
    ),
    activeWorkspace = WorkspaceId(1),
  )

  private fun AppState.withTerminal(id: Int, change: (TerminalInfo) -> TerminalInfo) =
    copy(terminals = terminals + (TerminalId(id) to change(terminals.getValue(TerminalId(id)))))

  @Test
  fun theModelsStayEqualWhenWhatChangedIsNotShown() {
    val changed = state.copy(windowFocused = false, settings = Settings(fontSize = 20), panelHidden = true, sideLens = "notes")
    assertEquals(state.tabBarModel(), changed.tabBarModel())
  }

  @Test
  fun aSpinnerStepInAnAgentsTitleLeavesTheTabBarModelEqual() {
    val stepped = state.withTerminal(1) { it.copy(title = "✶ Fix the login bug") }
    assertEquals(state.tabBarModel(), stepped.tabBarModel())
  }

  @Test
  fun aChangeInAnotherWorkspaceLeavesTheTabBarModelEqual() {
    val changed = state.withTerminal(3) { it.copy(process = "less", title = "notes.md") }
    assertEquals(state.tabBarModel(), changed.tabBarModel())
  }

  @Test
  fun aNewAgentTitleChangesTheTab() {
    val renamed = state.withTerminal(1) { it.copy(title = "✳ Write the release notes") }
    assertEquals(TabLabel.Agent("claude-code", "Write the release notes"), renamed.tabBarModel()!!.tabs.first().label)
  }

  @Test
  fun theTabBarSeparatesOnlyTabsThatAreBothInactive() {
    val three = state.copy(
      terminals = state.terminals + (TerminalId(4) to TerminalInfo(process = "top")),
      workspaces = listOf(state.workspaces[0].copy(tabs = state.workspaces[0].tabs + Tab(TabId(4), TerminalId(4)))),
    )
    assertEquals(listOf(false, false, true), three.tabBarModel()!!.tabs.map { it.separated })
  }

  @Test
  fun theNewTabMenuIsInTheModelOnlyWhileOpen() {
    assertNull(state.tabBarModel()!!.newTabMenu)
    assertEquals("why", state.withOverlays { it.copy(floating = Floating.NewTabMenu("why")) }.tabBarModel()!!.newTabMenu?.orchestratorSummary)
  }

  @Test
  fun thereIsNoTabBarModelWithoutAWorkspace() {
    assertNull(AppState().tabBarModel())
  }
}
