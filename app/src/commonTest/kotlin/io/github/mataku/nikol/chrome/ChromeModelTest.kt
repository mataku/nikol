package io.github.mataku.nikol.chrome

import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SidebarLayout
import io.github.mataku.nikol.settings.SidebarSettings
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Tab
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TabLabel
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.Workspace
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.state.withOverlays
import io.github.mataku.nikol.terminal.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
    val changed = state.copy(windowFocused = false, settings = Settings(fontSize = 20), panelHidden = true, sideMod = "notes")
    assertEquals(state.sidebarModel(), changed.sidebarModel())
    assertEquals(state.tabBarModel(), changed.tabBarModel())
  }

  @Test
  fun aSpinnerStepInAnAgentsTitleChangesNeitherModel() {
    val stepped = state.withTerminal(1) { it.copy(title = "✶ Fix the login bug") }
    assertEquals(state.sidebarModel(), stepped.sidebarModel())
    assertEquals(state.tabBarModel(), stepped.tabBarModel())
  }

  @Test
  fun aProgressReportChangesNoLineOfTheSidebar() {
    val reported = state.withTerminal(1) {
      it.copy(agent = it.agent.report(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, 40, "", "claude-code", "", ""), 1))
    }
    assertEquals(state.sidebarModel(), reported.sidebarModel())
  }

  @Test
  fun aChangeInAnotherWorkspaceLeavesTheTabBarModelEqual() {
    val changed = state.withTerminal(3) { it.copy(process = "less", title = "notes.md") }
    assertEquals(state.tabBarModel(), changed.tabBarModel())
  }

  @Test
  fun aNewAgentTitleChangesTheLinesAndTheTab() {
    val renamed = state.withTerminal(1) { it.copy(title = "✳ Write the release notes") }
    assertNotEquals(state.sidebarModel(), renamed.sidebarModel())
    assertEquals(TabLabel.Agent("claude-code", "Write the release notes"), renamed.tabBarModel()!!.tabs.first().label)
  }

  @Test
  fun theSidebarMarksTheActiveWorkspaceAndWhetherAnAgentWorks() {
    val model = state.sidebarModel()
    assertEquals(listOf(true, false), model.workspaces.map { it.active })
    assertTrue(model.anyWorking)
  }

  @Test
  fun theNestedSidebarPutsTheAgentsUnderTheirWorkspace() {
    val model = state.copy(settings = Settings(sidebar = SidebarSettings(SidebarLayout.NESTED))).sidebarModel()
    assertEquals(SidebarLayout.NESTED, model.layout)
    val lines = model.lines.map {
      when (it) {
        is SidebarLine.Workspace -> "workspace ${it.row.id.value}"
        is SidebarLine.Agent -> "tab ${it.line.tab.value}"
      }
    }
    assertEquals(listOf("workspace 1", "tab 1", "workspace 2"), lines)
    assertEquals(emptyList(), model.agents)
    assertTrue(model.anyWorking)
  }

  @Test
  fun theSplitSidebarHasNoNestedLines() {
    val model = state.sidebarModel()
    assertEquals(SidebarLayout.SPLIT, model.layout)
    assertEquals(emptyList(), model.lines)
  }

  @Test
  fun theSidebarMarksTheWorkspaceBeingRenamed() {
    val model = state.withOverlays { it.copy(renamingWorkspace = WorkspaceId(2)) }.sidebarModel()
    assertEquals(listOf(false, true), model.workspaces.map { it.renaming })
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
    assertEquals("why", state.withOverlays { it.copy(showingNewTabMenu = true, orchestratorSummary = "why") }.tabBarModel()!!.newTabMenu?.orchestratorSummary)
  }

  @Test
  fun thereIsNoTabBarModelWithoutAWorkspace() {
    assertNull(AppState().tabBarModel())
  }
}
