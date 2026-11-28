package io.github.mataku.nikol.run

import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.terminal.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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
    assertEquals(listOf("--dangerously-skip-permissions"), DEFAULT_AGENTS.getValue("claude").args)
    assertNull(DEFAULT_AGENTS.getValue("claude").writableDirFlag)
    assertEquals("--add-dir", DEFAULT_AGENTS.getValue("codex").writableDirFlag)
  }

  @Test
  fun configuredAgentsReplaceDefaultsByNameAndKeepTheRest() {
    val mine = AgentDefinition("claude", listOf("--permission-mode", "acceptEdits"))
    val agents = agentsWith(mapOf("claude" to mine, "gemini" to AgentDefinition("gemini")))
    assertEquals(mine, agents.getValue("claude"))
    assertEquals(DEFAULT_AGENTS.getValue("codex"), agents.getValue("codex"))
    assertEquals("gemini", agents.getValue("gemini").program)
  }

  @Test
  fun noConfiguredAgentsMeansTheDefaults() {
    assertEquals(DEFAULT_AGENTS, agentsWith(null))
  }

  @Test
  fun promptGetsTheInstructionToWriteTheResultFile() {
    val prompt = promptWithResult("Review the branch.", "/runs/1/result.md")
    assertEquals(
      "Review the branch.\n\nWhen you have finished, write your final report to `/runs/1/result.md`. Write it only once, after all the work is done.",
      prompt,
    )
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
  fun shellInputRunsTheStartScriptWithSh() {
    assertEquals("sh '/runs/1/start.sh'\r", startInput("/runs/1"))
  }
}
