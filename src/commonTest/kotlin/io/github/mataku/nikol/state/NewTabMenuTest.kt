package io.github.mataku.nikol.state

import io.github.mataku.nikol.persist.AgentApp
import io.github.mataku.nikol.settings.Settings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NewTabMenuTest {
  @Test
  fun theMenuOffersAShellTheAgentsAndTheSettings() {
    assertEquals(
      listOf<Command>(
        Command.CreateTab(NewTab.Shell),
        Command.CreateTab(NewTab.Agent(AgentApp.CLAUDE_CODE)),
        Command.CreateTab(NewTab.Agent(AgentApp.CODEX)),
        Command.CreateTab(NewTab.Orchestrator),
        Command.OpenSettings,
      ),
      NewTabItem.entries.map { it.command },
    )
  }

  @Test
  fun aShellTabTypesNothingAndAnAgentTabTypesItsProgram() {
    assertNull(launchInput(NewTab.Shell, Settings()))
    assertEquals("claude\r", launchInput(NewTab.Agent(AgentApp.CLAUDE_CODE), Settings()))
    assertEquals("codex\r", launchInput(NewTab.Agent(AgentApp.CODEX), Settings()))
  }

  @Test
  fun theOrchestratorIsClaudeCodeUnlessChosenAndStartsWithTheGuide() {
    assertEquals(AgentApp.CLAUDE_CODE, Settings().orchestratorApp)
    assertEquals(AgentApp.CODEX, Settings(orchestrator = "codex").orchestratorApp)
    assertEquals(AgentApp.CLAUDE_CODE, Settings(orchestrator = "gemini").orchestratorApp)
    assertEquals(
      "codex 'Run `nikol agent-guide` and follow it whenever I ask you to hand work to another agent.'\r",
      launchInput(NewTab.Orchestrator, Settings(orchestrator = "codex")),
    )
  }

  @Test
  fun theFirstArrowFromNothingHighlightedGoesToAnEnd() {
    assertEquals(0, menuStep(null, 1, 3))
    assertEquals(2, menuStep(null, -1, 3))
  }

  @Test
  fun arrowsStopAtTheEnds() {
    assertEquals(1, menuStep(0, 1, 3))
    assertEquals(2, menuStep(2, 1, 3))
    assertEquals(0, menuStep(0, -1, 3))
  }
}
