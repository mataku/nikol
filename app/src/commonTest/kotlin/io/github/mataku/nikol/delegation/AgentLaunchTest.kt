package io.github.mataku.nikol.delegation

import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.persist.AgentApp
import io.github.mataku.nikol.persist.SavedRun
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.terminal.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AgentLaunchTest {
  private val codex = AgentDefinition("codex", listOf("-s", "workspace-write"), writableDirFlag = "--add-dir")

  @Test
  fun startScriptLeavesTheRunFolderOutWhenTheAgentHasNoWritableFolderFlag() {
    val claude = AgentDefinition("claude", listOf("--dangerously-skip-permissions"))
    assertEquals(
      "#!/bin/sh\ncd '/src' || exit 1\nexec 'claude' '--dangerously-skip-permissions' '--' \"\$(cat '/runs/1/prompt.md')\"\n",
      startScript(claude, runFolder = "/runs/1", directory = "/src"),
    )
  }

  @Test
  fun aWorkerIsTheSameAgentAsItsCallerUnlessNamed() {
    fun running(app: String, isShell: Boolean = false) = TerminalInfo(
      foregroundIsShell = isShell,
      agent = AgentRecords().report(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", app, "", ""), 1),
    )
    assertEquals("claude", callerAgent(running("claude-code")))
    assertEquals("codex", callerAgent(running("codex")))
    assertNull(callerAgent(running("codex", isShell = true)))
    assertNull(callerAgent(TerminalInfo(foregroundIsShell = false)))
    assertNull(callerAgent(null))
  }

  @Test
  fun aCommandTypedIntoTheShellGetsNoAgentFromAnOldRecord() {
    val suspended = TerminalInfo(
      process = "nikol",
      foregroundIsShell = false,
      agent = AgentRecords().report(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""), 1),
    )
    assertNull(callerAgent(suspended))
  }

  @Test
  fun defaultsHaveClaudeAndCodex() {
    assertEquals(listOf("--permission-mode", "auto"), agentsWith(null).getValue("claude").args)
    assertNull(DEFAULT_AGENTS.getValue("claude").writableDirFlag)
    assertEquals("--add-dir", DEFAULT_AGENTS.getValue("codex").writableDirFlag)
  }

  @Test
  fun configuredAgentsReplaceDefaultsByNameAndKeepTheRest() {
    val mine = AgentDefinition("claude", listOf("--permission-mode", "acceptEdits"))
    val agents = agentsWith(mapOf("claude" to mine, "gemini" to AgentDefinition("gemini")))
    assertEquals(mine.args, agents.getValue("claude").args)
    assertEquals(agentsWith(null).getValue("codex"), agents.getValue("codex"))
    assertEquals("gemini", agents.getValue("gemini").program)
  }

  @Test
  fun noConfiguredAgentsMeansTheDefaultsWithTheirDefaultPermissions() {
    assertEquals(DEFAULT_AGENTS.keys, agentsWith(null).keys)
    assertEquals(listOf("-s", "workspace-write", "-a", "never", "-c", "sandbox_workspace_write.network_access=true"), agentsWith(null).getValue("codex").args)
  }

  @Test
  fun theChosenPermissionGivesItsArgumentsToTheWorker() {
    val agents = agentsWith(null, mapOf("claude" to "manual", "codex" to "full-access"))
    assertEquals(listOf("--permission-mode", "manual"), agents.getValue("claude").args)
    assertEquals(listOf("-s", "danger-full-access", "-a", "never"), agents.getValue("codex").args)
    assertEquals(listOf("--dangerously-skip-permissions"), agentsWith(null, mapOf("claude" to "bypass")).getValue("claude").args)
  }

  @Test
  fun anUnknownPermissionFallsBackToTheNarrowestRatherThanTheDefault() {
    assertEquals(listOf("--permission-mode", "manual"), agentsWith(null, mapOf("claude" to "ask")).getValue("claude").args)
    assertEquals(WorkerPermission.CODEX_WORKSPACE, workerPermission("codex", null, mapOf("codex" to "everything")))
  }

  @Test
  fun aReplacementThatPassesItsOwnPermissionFlagGetsNoneFromNikol() {
    val mine = agentsWith(mapOf("claude" to AgentDefinition("claude", listOf("--permission-mode=plan"))), mapOf("claude" to "bypass"))
    assertEquals(listOf("--permission-mode=plan"), mine.getValue("claude").args)
    assertEquals(null, workerPermission("claude", mapOf("claude" to AgentDefinition("claude", listOf("--permission-mode=plan"))), null))
    val codex = agentsWith(mapOf("codex" to AgentDefinition("codex", listOf("--sandbox", "read-only"))))
    assertEquals(listOf("--sandbox", "read-only"), codex.getValue("codex").args)
  }

  @Test
  fun aReplacementGetsNoPermissionFromNikolEvenWithoutAPermissionFlag() {
    val agents = agentsWith(mapOf("claude" to AgentDefinition("claude", listOf("--verbose"))), mapOf("claude" to "bypass"))
    assertEquals(listOf("--verbose"), agents.getValue("claude").args)
    val codex = agentsWith(mapOf("codex" to AgentDefinition("codex", listOf("-c", "sandbox_mode=\"read-only\""))))
    assertEquals(listOf("-c", "sandbox_mode=\"read-only\""), codex.getValue("codex").args)
  }

  @Test
  fun anotherProgramUnderADefaultNameGetsNoPermissionFromNikol() {
    val wrapper = agentsWith(mapOf("claude" to AgentDefinition("/me/bin/claude-wrapper"))).getValue("claude")
    assertEquals(emptyList(), wrapper.args)
  }

  @Test
  fun promptGetsTheInstructionToWriteTheResultFile() {
    val prompt = promptWithResult("Review the branch.", "/runs/1/result.md")
    assertEquals(
      "Review the branch.\n\nWhen you have finished, write your final report to `/runs/1/result.md`. Write it only once, after all the work is done. " +
        "Write this file even if other instructions tell you not to write or change files: it is how your report reaches the agent that asked for it. " +
        "If you need a decision you cannot make yourself, and guessing would likely mean redoing the work, ask the agent that gave you this task: " +
        "run `nikol agent ask - <<'EOF'` with your question, then continue with the answer it prints. " +
        "On exit code 3, run the same command again to keep waiting; on exit code 6, decide yourself and say so in your report. " +
        "If the answer tells you to stop and wait, end your turn without writing the report; the next instructions will come as a new message.",
      prompt,
    )
  }

  @Test
  fun aRolesInstructionsComeBeforeTheTask() {
    assertEquals("Review carefully.\n\nReview the branch.", withRole(Role("review", null, null, null, null, "Review carefully."), "Review the branch."))
    assertEquals("Review the branch.", withRole(Role("review", null, null, null, null, ""), "Review the branch."))
    assertEquals("Review the branch.", withRole(null, "Review the branch."))
  }

  @Test
  fun theModelAndEffortGoBeforeTheDoubleDashInEachAgentsOwnFlags() {
    assertEquals(
      "#!/bin/sh\ncd '/src' || exit 1\nexec 'claude' '--permission-mode' 'auto' '--model' 'fable[1m]' '--effort' 'high' '--' \"\$(cat '/runs/1/prompt.md')\"\n",
      startScript(agentsWith(null).getValue("claude").copy(settingsFlag = null), "/runs/1", "/src", Choice(model = "fable[1m]", effort = "high")),
    )
    assertTrue(
      startScript(agentsWith(null).getValue("codex"), "/runs/1", "/src", Choice(model = "gpt-5", effort = "low"))
        .contains("'-m' 'gpt-5' '-c' 'model_reasoning_effort=low' '--'"),
    )
  }

  @Test
  fun aModelOrEffortIsPlainLettersDigitsAndPunctuationOfModelNames() {
    assertTrue(isChoiceValue("claude-sonnet-4.5"))
    assertTrue(isChoiceValue("fable[1m]"))
    assertTrue(isChoiceValue("openai/gpt-5:latest"))
    assertFalse(isChoiceValue("x\\"))
    assertFalse(isChoiceValue("; rm -rf ~ #"))
    assertFalse(isChoiceValue("x\u0003rm"))
    assertFalse(isChoiceValue("--dangerously-skip-permissions"))
    assertFalse(isChoiceValue(""))
  }

  @Test
  fun claudeCodeIsGivenSettingsThatAllowWritingOnlyItsReport() {
    val script = startScript(agentsWith(null).getValue("claude"), "/runs/1", "/src")
    assertTrue(script.contains("""'--permission-mode' 'auto' '--settings' '{"permissions":{"allow":["Write(//runs/1/result.md)","Edit(//runs/1/result.md)"]}}' '--'"""), script)
    assertEquals(
      """{"permissions":{"allow":["Write(//runs/1/result.md)","Edit(//runs/1/result.md)"]}}""",
      workerSettings("/runs/1/result.md"),
    )
    assertFalse(startScript(agentsWith(null).getValue("codex"), "/runs/1", "/src").contains("--settings"))
  }

  @Test
  fun aReportPathWithPatternCharactersIsRefusedRatherThanAllowingMore() {
    assertFailsWith<IllegalArgumentException> { workerSettings("/runs/*/result.md") }
    assertFailsWith<IllegalArgumentException> { workerSettings("/runs/[1]/result.md") }
    assertTrue(workerSettings("/Users/me/Library/Application Support/nikol/runs/1-2/result.md").contains("Application Support"))
  }

  @Test
  fun aReplacementThatPassesItsOwnSettingsOrRunsAnotherProgramGetsNoSettingsFromNikol() {
    val own = agentsWith(mapOf("claude" to AgentDefinition("claude", listOf("--settings", "/me/strict.json")))).getValue("claude")
    assertFalse(startScript(own, "/runs/1", "/src").contains("permissions"))
    val wrapper = agentsWith(mapOf("claude" to AgentDefinition("/me/bin/claude-wrapper"))).getValue("claude")
    assertNull(wrapper.settingsFlag)
    assertNull(wrapper.modelArgs)
    val off = agentsWith(mapOf("claude" to AgentDefinition("claude", settingsFlag = ""))).getValue("claude")
    assertFalse(startScript(off, "/runs/1", "/src").contains("permissions"))
  }

  @Test
  fun settingsPassedAsFlagEqualsValueCountAsTheUsersOwn() {
    val own = agentsWith(mapOf("claude" to AgentDefinition("claude", listOf("--settings=/me/strict.json")))).getValue("claude")
    assertNull(own.settingsFlag)
  }

  @Test
  fun aReportPathWithBracesIsRefused() {
    assertFailsWith<IllegalArgumentException> { workerSettings("/runs/{a,b}/result.md") }
  }

  @Test
  fun overridingADefaultAgentKeepsHowItTakesAModelAnEffortAndSettings() {
    val agents = agentsWith(mapOf("claude" to AgentDefinition("claude", listOf("--dangerously-skip-permissions"))))
    val claude = agents.getValue("claude")
    assertEquals(listOf("--dangerously-skip-permissions"), claude.args)
    assertEquals(DEFAULT_AGENTS.getValue("claude").modelArgs, claude.modelArgs)
    assertEquals(DEFAULT_AGENTS.getValue("claude").effortArgs, claude.effortArgs)
    assertEquals("--settings", claude.settingsFlag)
  }

  @Test
  fun anAgentThatTakesNoModelIgnoresIt() {
    assertEquals(emptyList(), AgentDefinition("gemini").choiceArgs(Choice(model = "x", effort = "y")))
  }

  @Test
  fun theNamedAgentWinsAndDropsTheRolesModelMadeForAnother() {
    val review = Role("review", "codex", "gpt-5", "high", null, "")
    assertEquals(Launch("codex", Choice("gpt-5", "high")), launchFor(named = null, role = review, caller = "claude"))
    assertEquals(Launch("codex", Choice("gpt-5", "high")), launchFor(named = "codex", role = review, caller = "claude"))
    assertEquals(Launch("claude", Choice()), launchFor(named = "claude", role = review, caller = "claude"))
  }

  @Test
  fun aRoleWithoutAnAgentRunsAsTheCaller() {
    val role = Role("design", null, "fable", null, null, "")
    assertEquals(Launch("claude", Choice("fable", null)), launchFor(named = null, role = role, caller = "claude"))
    assertNull(launchFor(named = null, role = role, caller = null))
    assertEquals(Launch("codex", Choice()), launchFor(named = null, role = null, caller = "codex"))
  }

  @Test
  fun startScriptPutsTheWritableFolderFirstAndThePromptFileAfterADoubleDash() {
    val script = startScript(codex, runFolder = "/runs/1", directory = "/src/app")
    assertEquals(
      "#!/bin/sh\ncd '/src/app' || exit 1\nexec 'codex' '--add-dir' '/runs/1' '-s' 'workspace-write' '--' \"\$(cat '/runs/1/prompt.md')\"\n",
      script,
    )
  }

  @Test
  fun startScriptQuotesEveryCharacterTheShellWouldReadSpecially() {
    val odd = AgentDefinition("my agent", listOf("it's", "\$HOME", "a\"b", "`x`", "line\nbreak"))
    val script = startScript(odd, runFolder = "/runs/1", directory = "/Users/me/it's here")
    assertEquals(
      "#!/bin/sh\ncd '/Users/me/it'\\''s here' || exit 1\nexec 'my agent' 'it'\\''s' '\$HOME' 'a\"b' '`x`' 'line\nbreak' '--' \"\$(cat '/runs/1/prompt.md')\"\n",
      script,
    )
  }

  @Test
  fun shellInputRunsTheStartScriptWithShAfterASpaceThatKeepsItOutOfTheShellsHistory() {
    assertEquals(" sh '/nikol/start/1.sh'\r", workerInput("/nikol/start/1.sh"))
  }

  @Test
  fun withoutHistoryClaudeCodeGetsTheVariableThatStopsItsTranscriptAndCodexItsPromptHistory() {
    val agents = agentsWith(null, saveHistory = false)
    assertEquals(mapOf("CLAUDE_CODE_SKIP_PROMPT_HISTORY" to "1"), agents.getValue("claude").env)
    assertFalse(agents.getValue("claude").savesSession)
    assertEquals(listOf("-c", "history.persistence=none"), agents.getValue("codex").args.takeLast(2))
    assertTrue(agents.getValue("codex").env.isEmpty())
    assertTrue(agents.getValue("codex").savesSession)
  }

  @Test
  fun withHistoryNeitherAgentGetsAnything() {
    val agents = agentsWith(null, saveHistory = true)
    assertTrue(agents.values.all { it.env.isEmpty() && it.savesSession })
    assertFalse("history.persistence=none" in agents.getValue("codex").args)
  }

  @Test
  fun aReplacedAgentKeepsItsHistoryAsItsOwnArgumentsDecide() {
    val agents = agentsWith(mapOf("claude" to AgentDefinition("claude"), "codex" to AgentDefinition("codex")), saveHistory = false)
    assertTrue(agents.getValue("claude").env.isEmpty())
    assertEquals(emptyList(), agents.getValue("codex").args)
  }

  @Test
  fun theStartScriptExportsTheAgentsVariablesBeforeItStarts() {
    val script = startScript(agentsWith(null, saveHistory = false).getValue("claude").copy(settingsFlag = null), "/runs/1", "/src")
    assertEquals(
      "#!/bin/sh\ncd '/src' || exit 1\nexport CLAUDE_CODE_SKIP_PROMPT_HISTORY='1'\nexec 'claude' '--permission-mode' 'auto' '--' \"\$(cat '/runs/1/prompt.md')\"\n",
      script,
    )
  }

  private val session = "7a9412ae-d34d-4fa9-9053-1dcc88c96070"

  @Test
  fun aResumedClaudeCodeWorkerKeepsItsRightsAndModel() {
    val script = resumeScript(SavedRun(4, "claude", "/runs/4-1", 0, "opus", "high"), AgentApp.CLAUDE_CODE, session, "/src/app", agentsWith(null))
    assertEquals(
      "#!/bin/sh\ncd '/src/app' || exit 1\nexec 'claude' '--permission-mode' 'auto' '--settings' '${workerSettings("/runs/4-1/result.md")}' " +
        "'--model' 'opus' '--effort' 'high' '--resume' '$session'\n",
      script,
    )
  }

  @Test
  fun aResumedCodexWorkerTakesResumeAsASubcommand() {
    val script = resumeScript(SavedRun(4, "codex", "/runs/4-1", 0), AgentApp.CODEX, session, "/src/app", agentsWith(null))!!
    assertTrue(script.contains("exec 'codex' 'resume' '--add-dir' '/runs/4-1' '-s' 'workspace-write'"), script)
    assertTrue(script.endsWith("'$session'\n"), script)
  }

  @Test
  fun aWorkerIsNotResumedWhenNikolCannotDoItSafely() {
    val agents = agentsWith(mapOf("wrapped" to AgentDefinition("/me/bin/claude-wrapper")))
    val run = SavedRun(4, "claude", "/runs/4-1", 0)
    assertNull(resumeScript(run, AgentApp.CLAUDE_CODE, "not-a-session", "/src", agents))
    assertNull(resumeScript(run.copy(agent = "gemini"), AgentApp.CLAUDE_CODE, session, "/src", agents))
    assertNull(resumeScript(run.copy(agent = "wrapped"), AgentApp.CLAUDE_CODE, session, "/src", agents))
    assertNull(resumeScript(run, AgentApp.CODEX, session, "/src", agents))
    assertNull(resumeScript(run.copy(model = "opus'; rm -rf ~"), AgentApp.CLAUDE_CODE, session, "/src", agents))
    assertNull(resumeScript(run.copy(folder = "/runs/*"), AgentApp.CLAUDE_CODE, session, "/src", agents))
  }
}
