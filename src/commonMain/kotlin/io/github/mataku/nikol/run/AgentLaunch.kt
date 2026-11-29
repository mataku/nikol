package io.github.mataku.nikol.run

import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.runningAgent
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class AgentDefinition(
  val program: String,
  val args: List<String> = emptyList(),
  val writableDirFlag: String? = null,
  val reportsStatus: Boolean = true,
  /** How a model and an effort are passed, with `{value}` for the value; null when the agent takes none. */
  val modelArgs: List<String>? = null,
  val effortArgs: List<String>? = null,
  /** The flag that takes settings as JSON, through which nikol allows writing the report; null when the agent can already write there, and "" to turn it off in a replacement of a default. */
  val settingsFlag: String? = null,
)

/** A model and an effort to start an agent with; null leaves the agent's own default. */
data class Choice(val model: String? = null, val effort: String? = null)

private val CHOICE_VALUE = Regex("[A-Za-z0-9._:/\\[\\]][A-Za-z0-9._:/\\[\\]-]*")

// Checked rather than quoted harder: the orchestrator's line goes to the user's own shell, and fish reads \' and \\ inside single quotes,
// so a value ending in a backslash would end the quote early; a control character would act as a key whatever the quoting.
fun isChoiceValue(value: String): Boolean = CHOICE_VALUE.matches(value)

fun AgentDefinition.choiceArgs(choice: Choice): List<String> =
  filled(modelArgs, choice.model) + filled(effortArgs, choice.effort)

private fun filled(template: List<String>?, value: String?): List<String> =
  if (template == null || value == null) emptyList() else template.map { it.replace("{value}", value) }

data class Launch(val agent: String, val choice: Choice)

// A named agent replaces the role's, and then the role's model and effort are left out: they were chosen for the role's agent.
fun launchFor(named: String?, role: Role?, caller: String?): Launch? {
  val agent = named ?: role?.agent ?: caller ?: return null
  val keeps = role != null && (named == null || named == role.agent)
  return Launch(agent, if (keeps) Choice(role.model, role.effort) else Choice())
}

fun withRole(role: Role?, task: String): String =
  if (role == null || role.instructions.isBlank()) task else "${role.instructions.trimEnd()}\n\n$task"

// Claude Code is given no --add-dir: it asks whether to trust an added folder in every session, and each run has a new folder.
// Instead its settings allow writing that one report, which auto mode would otherwise judge on its own, as a write outside the project into ~/Library.
// Auto mode is the default rather than --dangerously-skip-permissions: that warns on every start until someone accepts, and nikol must not accept for the user,
// so a worker would stop there. A command auto mode refuses usually goes back to the worker, which carries on; only refusals that pile up turn into
// a question to the user, and then the caller's wait returns attention.
val DEFAULT_AGENTS: Map<String, AgentDefinition> = mapOf(
  "claude" to AgentDefinition(
    "claude",
    modelArgs = listOf("--model", "{value}"),
    effortArgs = listOf("--effort", "{value}"),
    settingsFlag = "--settings",
  ),
  "codex" to AgentDefinition(
    "codex",
    writableDirFlag = "--add-dir",
    modelArgs = listOf("-m", "{value}"),
    effortArgs = listOf("-c", "model_reasoning_effort={value}"),
  ),
)

/** How a worker of a default agent may act without asking; the first of each agent is its default. */
enum class WorkerPermission(val id: String, val agent: String, val label: String, val args: List<String>, val note: String) {
  CLAUDE_AUTO("auto", "claude", "Auto", listOf("--permission-mode", "auto"), "Claude Code decides which actions need your answer"),
  CLAUDE_ASK("manual", "claude", "Ask every time", listOf("--permission-mode", "manual"), "The worker waits in its tab for your answer to each action"),
  CLAUDE_BYPASS(
    "bypass",
    "claude",
    "Bypass permissions",
    listOf("--dangerously-skip-permissions"),
    "Runs every action without asking; until you accept its warning once in Claude Code yourself, each worker stops at it",
  ),
  CODEX_WORKSPACE(
    "workspace-write",
    "codex",
    "Workspace write with network",
    listOf("-s", "workspace-write", "-a", "never", "-c", "sandbox_workspace_write.network_access=true"),
    "Writes in the project and the run folder, never asks",
  ),
  CODEX_FULL("full-access", "codex", "Full access", listOf("-s", "danger-full-access", "-a", "never"), "No sandbox, never asks"),
  ;

  companion object {
    fun of(agent: String): List<WorkerPermission> = entries.filter { it.agent == agent }
  }
}

private val PERMISSION_FLAGS = mapOf(
  "claude" to setOf("--permission-mode", "--dangerously-skip-permissions", "--allow-dangerously-skip-permissions"),
  "codex" to setOf("-s", "--sandbox", "-a", "--ask-for-approval", "--full-auto", "--dangerously-bypass-approvals-and-sandbox", "--yolo"),
)

/** The permission nikol gives a worker of [name], or null when it gives none: the agent is not a default, runs another program, or already passes its own flag. */
fun workerPermission(name: String, configured: Map<String, AgentDefinition>?, chosen: Map<String, String>?): WorkerPermission? {
  val choices = WorkerPermission.of(name).ifEmpty { return null }
  val agent = configured?.get(name)
  if (agent != null) {
    if (agent.program != DEFAULT_AGENTS.getValue(name).program) return null
    val flags = PERMISSION_FLAGS.getValue(name)
    if (agent.args.any { arg -> arg in flags || flags.any { arg.startsWith("$it=") } }) return null
  }
  return choices.firstOrNull { it.id == chosen?.get(name) } ?: choices.first()
}

// An agent of the settings that replaces a default keeps the default's ways of taking a model, an effort and settings where it gives none,
// so that changing claude's arguments does not quietly drop a role's model. Only for the same program, since a wrapper may take none of them,
// and no settings flag when the arguments already pass one: a second --settings could override the user's own rules.
// A worker's permission is given only where the user's own arguments pass none, so that a flag they chose is never countered by a second one.
fun agentsWith(configured: Map<String, AgentDefinition>?, permissions: Map<String, String>? = null): Map<String, AgentDefinition> =
  (DEFAULT_AGENTS + configured.orEmpty().mapValues { (name, agent) ->
    val default = DEFAULT_AGENTS[name]?.takeIf { it.program == agent.program } ?: return@mapValues agent
    agent.copy(
      modelArgs = agent.modelArgs ?: default.modelArgs,
      effortArgs = agent.effortArgs ?: default.effortArgs,
      settingsFlag = agent.settingsFlag ?: default.settingsFlag?.takeIf { flag -> agent.args.none { it == flag || it.startsWith("$flag=") } },
    )
  }).mapValues { (name, agent) ->
    val permission = workerPermission(name, configured, permissions) ?: return@mapValues agent
    agent.copy(args = permission.args + agent.args)
  }

const val PROMPT_FILE = "prompt.md"
const val START_FILE = "start.sh"
const val RESULT_FILE = "result.md"
private val PATTERN_CHARACTERS = setOf('*', '?', '[', ']', '{', '}', '\\', '!')

// Claude Code's rule paths starting with "//" are absolute; only the report is allowed, and nothing else is changed.
// Passed as an argument rather than a file, which another worker could change between nikol writing it and Claude Code reading it.
// A path with a pattern character is refused, since the rule would then match more than the one file.
fun workerSettings(resultPath: String): String {
  require(resultPath.none { it in PATTERN_CHARACTERS }) { "the report's path $resultPath has a pattern character" }
  val rules = listOf("Write", "Edit").map { JsonPrimitive("$it(/$resultPath)") }
  return JsonObject(mapOf("permissions" to JsonObject(mapOf("allow" to JsonArray(rules))))).toString()
}

// The prompt goes last after "--": Claude Code's --add-dir takes any number of values and would read the prompt as one more folder.
private fun AgentDefinition.command(runFolder: String, choice: Choice): List<String> =
  listOf(program) + writableDirFlag?.let { listOf(it, runFolder) }.orEmpty() + args +
    settingsFlag?.takeIf { it.isNotEmpty() }?.let { listOf(it, workerSettings("$runFolder/$RESULT_FILE")) }.orEmpty() + choiceArgs(choice) + "--"

fun promptWithResult(prompt: String, resultPath: String): String =
  "${prompt.trimEnd()}\n\nWhen you have finished, write your final report to `$resultPath`. Write it only once, after all the work is done. " +
    "Write this file even if other instructions tell you not to write or change files: it is how your report reaches the agent that asked for it."

// A script rather than the command typed into the shell, since fish and zsh quote differently and `sh '<path>'` means the same in both.
fun startScript(agent: AgentDefinition, runFolder: String, directory: String, choice: Choice = Choice()): String {
  val command = agent.command(runFolder, choice).joinToString(" ", transform = ::shellQuoted)
  return "#!/bin/sh\ncd ${shellQuoted(directory)} || exit 1\nexec $command \"\$(cat ${shellQuoted("$runFolder/$PROMPT_FILE")})\"\n"
}

fun startInput(runFolder: String): String = "sh ${shellQuoted("$runFolder/$START_FILE")}\r"

fun shellQuoted(text: String): String = "'" + text.replace("'", "'\\''") + "'"

// With nikol itself in the foreground, the user typed the command into the shell, and the record is left over from an agent that was suspended or killed.
// Agents run their commands without the terminal, so the agent stays in the foreground while they call nikol.
fun callerAgent(caller: TerminalInfo?): String? = caller?.takeIf { it.process != CLI_PROGRAM }?.runningAgent?.program

const val CLI_PROGRAM = "nikol"
