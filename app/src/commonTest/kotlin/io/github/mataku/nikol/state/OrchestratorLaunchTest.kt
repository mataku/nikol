package io.github.mataku.nikol.state

import io.github.mataku.nikol.protocol.guideWith
import io.github.mataku.nikol.delegation.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.delegation.AgentDefinition
import io.github.mataku.nikol.delegation.Role
import io.github.mataku.nikol.delegation.promptWithResult
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.WorkerSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class OrchestratorLaunchTest {
  private val folder = "/Users/me/Library/Application Support/nikol/orchestrator"

  private fun ready(role: Role?) = (orchestratorLaunch(Settings(), role, folder) as OrchestratorPlan.Ready).launch

  private fun orchestrator(agent: String? = null, model: String? = null, effort: String? = null) =
    Role(ORCHESTRATOR_ROLE, agent, model, effort, null, "Review every change with codex.")

  @Test
  fun claudeCodeGetsTheGuideAndTheRoleInAFileAddedToItsSystemPrompt() {
    val launch = ready(orchestrator())
    assertEquals("claude '--append-system-prompt-file' '$folder/prompt.md'\r", launch.input)
    assertEquals(mapOf("prompt.md" to guideWith("Review every change with codex.")), launch.files)
  }

  @Test
  fun claudeCodeStartsWithTheRolesModelAndEffort() {
    val launch = ready(orchestrator(model = "fable[1m]", effort = "high"))
    assertEquals("claude '--model' 'fable[1m]' '--effort' 'high' '--append-system-prompt-file' '$folder/prompt.md'\r", launch.input)
  }

  @Test
  fun withoutARoleTheOrchestratorIsClaudeCodeWithTheGuideAlone() {
    assertEquals(mapOf("prompt.md" to guideWith(null)), ready(null).files)
  }

  @Test
  fun codexGetsTheSameTextAsDeveloperInstructionsThroughAScript() {
    val launch = ready(orchestrator(agent = "codex", model = "gpt-5"))
    assertEquals("sh '$folder/start.sh'\r", launch.input)
    assertEquals(
      "#!/bin/sh\nexec 'codex' '-m' 'gpt-5' '-c' \"developer_instructions=\$(cat '$folder/instructions.toml')\"\n",
      launch.files.getValue("start.sh"),
    )
    assertEquals(tomlString(guideWith("Review every change with codex.")), launch.files.getValue("instructions.toml"))
    assertEquals(guideWith("Review every change with codex."), launch.files.getValue("prompt.md"))
  }

  @Test
  fun theOrchestratorPassesItsModelTheDefaultWayWhateverClaudeIsSetToInTheSettings() {
    val settings = Settings(agents = mapOf("claude" to AgentDefinition("/opt/homebrew/bin/claude")))
    val launch = (orchestratorLaunch(settings, orchestrator(model = "fable"), folder) as OrchestratorPlan.Ready).launch
    assertEquals("claude '--model' 'fable' '--append-system-prompt-file' '$folder/prompt.md'\r", launch.input)
  }

  @Test
  fun theSettingsShowWhatNikolAddsToAWorkersPrompt() {
    assertEquals(
      listOf(
        "Before the task: the role's instructions, when the agent names a role",
        "After the task: " + promptWithResult("", "<run folder>/result.md").trim(),
      ),
      workerPromptLines(),
    )
  }

  @Test
  fun aModelOrEffortThatCouldBreakTheShellLineIsRefusedWithTheReason() {
    assertEquals(
      OrchestratorPlan.Refused("roles/orchestrator.md has a model or an effort nikol does not pass on; use letters, digits and . _ : / [ ] -"),
      orchestratorLaunch(Settings(), orchestrator(model = "x\\", effort = "; echo INJECTED #"), folder),
    )
  }

  @Test
  fun anAgentTheMenuCannotStartIsRefusedWithTheReason() {
    assertEquals(
      OrchestratorPlan.Refused("roles/orchestrator.md names gemini; the menu starts only claude or codex"),
      orchestratorLaunch(Settings(), orchestrator(agent = "gemini"), folder),
    )
  }

  @Test
  fun codexIsNotStartedWithInstructionsTooLongToPassAsAnArgument() {
    val role = Role(ORCHESTRATOR_ROLE, "codex", null, null, null, "\u0001".repeat(200_000))
    assertEquals(OrchestratorPlan.Refused("roles/orchestrator.md is too long to pass to Codex"), orchestratorLaunch(Settings(), role, folder))
  }

  @Test
  fun theSettingsShowTheLineEachAgentStartsWith() {
    assertEquals(
      listOf(
        "Claude Code: claude --model <model> --effort <effort> --append-system-prompt-file ~/o/prompt.md",
        "Codex: sh ~/o/start.sh, which runs codex -m <model> -c model_reasoning_effort=<effort> -c developer_instructions=\"\$(cat ~/o/instructions.toml)\"",
      ),
      orchestratorLines(Settings(), "~/o"),
    )
  }

  @Test
  fun theSettingsShowWhatNikolAddsToEachWorkerWhenItsHistoryIsSaved() {
    assertEquals(
      listOf(
        "claude: claude --permission-mode auto --settings <settings that allow writing its report> --model <model> --effort <effort>",
        "claude, resumed after nikol restarts: claude --permission-mode auto --settings <settings that allow writing its report> --model <model> --effort <effort> " +
          "--resume <session>",
        "codex: codex --add-dir <run folder> -s workspace-write -a never -c sandbox_workspace_write.network_access=true -m <model> -c model_reasoning_effort=<effort>",
        "codex, resumed after nikol restarts: codex resume --add-dir <run folder> -s workspace-write -a never -c sandbox_workspace_write.network_access=true " +
          "-m <model> -c model_reasoning_effort=<effort> <session>",
      ),
      workerLines(Settings(workers = WorkerSettings(saveHistory = true))),
    )
  }

  @Test
  fun withoutHistoryTheSettingsShowTheVariableAndTheFlagAndNoResumeForClaudeCode() {
    assertEquals(
      listOf(
        "claude: CLAUDE_CODE_SKIP_PROMPT_HISTORY=1 claude --permission-mode auto --settings <settings that allow writing its report> --model <model> --effort <effort>",
        "codex: codex --add-dir <run folder> -s workspace-write -a never -c sandbox_workspace_write.network_access=true -c history.persistence=none " +
          "-m <model> -c model_reasoning_effort=<effort>",
        "codex, resumed after nikol restarts: codex resume --add-dir <run folder> -s workspace-write -a never -c sandbox_workspace_write.network_access=true " +
          "-c history.persistence=none -m <model> -c model_reasoning_effort=<effort> <session>",
      ),
      workerLines(Settings()),
    )
  }

  @Test
  fun aTomlStringEscapesQuotesBackslashesAndControlCharacters() {
    assertEquals("\"a\\\"b\\\\c\\nd\\te\\u0001\"", tomlString("a\"b\\c\nd\te\u0001"))
  }
}
