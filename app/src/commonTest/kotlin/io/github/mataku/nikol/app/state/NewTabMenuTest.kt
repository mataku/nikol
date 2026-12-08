package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.persist.AgentApp
import io.github.mataku.nikol.app.delegation.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.app.delegation.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NewTabMenuTest {
  @Test
  fun theMenuOffersAShellTheAgentsAndTheOrchestrationSettings() {
    assertEquals(
      listOf<Command>(
        Command.CreateTab(NewTab.Shell),
        Command.CreateTab(NewTab.Agent(AgentApp.CLAUDE_CODE)),
        Command.CreateTab(NewTab.Agent(AgentApp.CODEX)),
        Command.CreateTab(NewTab.Orchestrator),
        Command.OpenSettings(SettingsPage.ORCHESTRATION),
      ),
      NewTabItem.entries.map { it.command },
    )
  }

  @Test
  fun aShellTabTypesNothingAndAnAgentTabTypesItsProgram() {
    assertNull(launchInput(NewTab.Shell))
    assertEquals("claude\r", launchInput(NewTab.Agent(AgentApp.CLAUDE_CODE)))
    assertEquals("codex\r", launchInput(NewTab.Agent(AgentApp.CODEX)))
  }

  private fun orchestrator(agent: String? = null, model: String? = null, effort: String? = null) =
    Role(ORCHESTRATOR_ROLE, agent, model, effort, null, "Review every change with codex.")

  @Test
  fun theOrchestratorIsClaudeCodeUnlessItsRoleNamesAnother() {
    assertEquals(AgentApp.CLAUDE_CODE, orchestratorApp(null))
    assertEquals(AgentApp.CLAUDE_CODE, orchestratorApp(orchestrator()))
    assertEquals(AgentApp.CODEX, orchestratorApp(orchestrator(agent = "codex")))
    assertNull(orchestratorApp(orchestrator(agent = "gemini")))
  }

  @Test
  fun anOrchestratorOfAnAgentTheMenuCannotStartStartsNothingAndSaysSo() {
    assertEquals("Codex hands work to other agents in new tabs", orchestratorSummary(orchestrator(agent = "codex")))
    assertEquals("roles/orchestrator.md names gemini; the menu starts only claude or codex", orchestratorSummary(orchestrator(agent = "gemini")))
  }

  @Test
  fun theMenuSaysSoWhenTheOrchestratorsModelCannotBePassedOn() {
    assertTrue(orchestratorSummary(orchestrator(model = "x\\")).startsWith("roles/orchestrator.md has a model or an effort"))
  }

  @Test
  fun anUnknownAgentIsShownOnOneLine() {
    val summary = orchestratorSummary(orchestrator(agent = "gem\tini\u0007x"))
    assertTrue(summary.none { it < ' ' }, summary)
  }

  @Test
  fun anUnknownAgentIsShownWithoutInvisibleCharactersAndCutShort() {
    val summary = orchestratorSummary(orchestrator(agent = "gem\u202Eini" + "x".repeat(300)))
    assertTrue("\u202E" !in summary, summary)
    assertTrue(summary.length < 120, summary)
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
