package io.github.mataku.nikol.run

import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.runningAgent
import kotlinx.serialization.Serializable

@Serializable
data class AgentDefinition(
  val program: String,
  val args: List<String> = emptyList(),
  val writableDirFlag: String? = null,
  val reportsStatus: Boolean = true,
)

// Claude Code is given no --add-dir: it asks whether to trust an added folder in every session, and each run has a new folder.
val DEFAULT_AGENTS: Map<String, AgentDefinition> = mapOf(
  "claude" to AgentDefinition("claude", listOf("--dangerously-skip-permissions")),
  "codex" to AgentDefinition(
    "codex",
    listOf("-s", "workspace-write", "-a", "never", "-c", "sandbox_workspace_write.network_access=true"),
    writableDirFlag = "--add-dir",
  ),
)

fun agentsWith(configured: Map<String, AgentDefinition>?): Map<String, AgentDefinition> = DEFAULT_AGENTS + configured.orEmpty()

const val PROMPT_FILE = "prompt.md"
const val START_FILE = "start.sh"
const val RESULT_FILE = "result.md"

// The prompt goes last after "--": Claude Code's --add-dir takes any number of values and would read the prompt as one more folder.
private fun AgentDefinition.command(runFolder: String): List<String> =
  listOf(program) + writableDirFlag?.let { listOf(it, runFolder) }.orEmpty() + args + "--"

fun promptWithResult(prompt: String, resultPath: String): String =
  "${prompt.trimEnd()}\n\nWhen you have finished, write your final report to `$resultPath`. Write it only once, after all the work is done."

// A script rather than the command typed into the shell, since fish and zsh quote differently and `sh '<path>'` means the same in both.
fun startScript(agent: AgentDefinition, runFolder: String, directory: String): String {
  val command = agent.command(runFolder).joinToString(" ", transform = ::shellQuoted)
  return "#!/bin/sh\ncd ${shellQuoted(directory)} || exit 1\nexec $command \"\$(cat ${shellQuoted("$runFolder/$PROMPT_FILE")})\"\n"
}

fun startInput(runFolder: String): String = "sh ${shellQuoted("$runFolder/$START_FILE")}\r"

fun shellQuoted(text: String): String = "'" + text.replace("'", "'\\''") + "'"

// With nikol itself in the foreground, the user typed the command into the shell, and the record is left over from an agent that was suspended or killed.
// Agents run their commands without the terminal, so the agent stays in the foreground while they call nikol.
fun callerAgent(caller: TerminalInfo?): String? = caller?.takeIf { it.process != CLI_PROGRAM }?.runningAgent?.program

const val CLI_PROGRAM = "nikol"
