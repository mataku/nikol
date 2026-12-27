package io.github.mataku.nikol.app.delegation

import io.github.mataku.nikol.app.persist.AgentApp
import io.github.mataku.nikol.app.persist.SavedRun
import io.github.mataku.nikol.app.persist.isSessionId
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.delegation.AgentDefinition
import io.github.mataku.nikol.settings.core.delegation.WorkerPermission
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.runningAgent
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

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

/** The permission nikol gives a worker of [name], or null when it gives none: the agent is not a default, or the user's agents setting replaces it. */
// A replacement gets none, rather than one unless its arguments pass a known flag: a list of flags would miss some, such as Codex's
// -c sandbox_mode=… or a profile, and nikol's -s and -a would then override a worker the user made read-only.
fun workerPermission(name: String, configured: Map<String, AgentDefinition>?, chosen: Map<String, String>?): WorkerPermission? {
  if (configured?.containsKey(name) == true) return null
  val choices = WorkerPermission.of(name).ifEmpty { return null }
  val id = chosen?.get(name) ?: return choices.first()
  return choices.firstOrNull { it.id == id } ?: WorkerPermission.narrowest(name) ?: choices.first()
}

// The one variable of an agent's that Nikol sets, only while Save workers' history or Save scheduled runs' history is off.
@Suppress("AgentSetup")
const val SKIP_HISTORY_VARIABLE = "CLAUDE_CODE_SKIP_PROMPT_HISTORY"

// Claude Code's --no-session-persistence works only with -p, and Codex's --ephemeral only in codex exec, so the TUI that workers run in needs these.
// Codex has no way to keep its session itself off disk; only its prompt history goes.
private fun AgentDefinition.withoutHistory(name: String): AgentDefinition = when (name) {
  "claude" -> copy(env = env + (SKIP_HISTORY_VARIABLE to "1"))
  "codex" -> copy(args = args + listOf("-c", "history.persistence=none"))
  else -> this
}

/** Whether the agent keeps the worker's conversation on disk, which resuming it after a restart needs. */
val AgentDefinition.savesSession: Boolean get() = SKIP_HISTORY_VARIABLE !in env

fun Settings.workerAgents(): Map<String, AgentDefinition> = agentsWith(agents, workerPermissions, workers.saveHistory)

fun agentsWith(configured: Map<String, AgentDefinition>?, permissions: Map<String, String>? = null, saveHistory: Boolean = true): Map<String, AgentDefinition> =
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
  }.mapValues { (name, agent) -> if (saveHistory || configured?.containsKey(name) == true) agent else agent.withoutHistory(name) }

// Without what nikol adds for a worker (the run folder it may write, its settings and permission flags): a scheduled run is the user's own command, run as if typed.
fun scheduledAgent(name: String, configured: Map<String, AgentDefinition>?, saveHistory: Boolean): AgentDefinition? {
  val agent = (DEFAULT_AGENTS + configured.orEmpty())[name]?.copy(writableDirFlag = null, settingsFlag = null) ?: return null
  return if (saveHistory || configured?.containsKey(name) == true) agent else agent.withoutHistory(name)
}

const val PROMPT_FILE = "prompt.md"
const val RESULT_FILE = "result.md"
private val PATTERN_CHARACTERS = setOf('*', '?', '[', ']', '{', '}', '\\', '!')

// Claude Code's rule paths starting with "//" are absolute; only the report is allowed, and nothing else is changed.
// Passed as an argument rather than a file, which another worker could change between nikol writing it and Claude Code reading it.
// A path with a pattern character is refused, since the rule would then match more than the one file.
fun workerSettings(resultPath: String): String {
  require(resultPath.none { it in PATTERN_CHARACTERS }) { "the report's path $resultPath has a pattern character" }
  return allowing(listOf("Write", "Edit").map { "$it(/$resultPath)" })
}

/** Claude Code settings that allow reading and writing under [folder], a project's notes, or null when its path has a pattern character. */
fun folderSettings(folder: String): String? {
  if (folder.any { it in PATTERN_CHARACTERS }) return null
  return allowing(listOf("Read", "Write", "Edit").map { "$it(/$folder/**)" })
}

private fun allowing(rules: List<String>): String = JsonObject(mapOf("permissions" to JsonObject(mapOf("allow" to JsonArray(rules.map(::JsonPrimitive)))))).toString()

private fun AgentDefinition.flags(runFolder: String, choice: Choice): List<String> =
  writableDirFlag?.let { listOf(it, runFolder) }.orEmpty() + args +
    settingsFlag?.takeIf { it.isNotEmpty() }?.let { listOf(it, workerSettings("$runFolder/$RESULT_FILE")) }.orEmpty() + choiceArgs(choice)

// The prompt goes last after "--": Claude Code's --add-dir takes any number of values and would read the prompt as one more folder.
private fun AgentDefinition.command(runFolder: String, choice: Choice): List<String> = listOf(program) + flags(runFolder, choice) + "--"

fun promptWithResult(prompt: String, resultPath: String): String =
  "${prompt.trimEnd()}\n\nWhen you have finished, write your final report to `$resultPath`. Write it only once, after all the work is done. " +
    "Write this file even if other instructions tell you not to write or change files: it is how your report reaches the agent that asked for it. " +
    "If you need a decision you cannot make yourself, and guessing would likely mean redoing the work, ask the agent that gave you this task: " +
    "run `nikol agent ask - <<'EOF'` with your question, then continue with the answer it prints. " +
    "On exit code 3, run the same command again to keep waiting; on exit code 6, decide yourself and say so in your report. " +
    "If the answer tells you to stop and wait, end your turn without writing the report; the next instructions will come as a new message."

// A script rather than the command typed into the shell, since fish and zsh quote differently and `sh '<path>'` means the same in both.
// The agent's TUI rather than a headless mode such as `claude -p`: the TUI asks before it uses an API key in the environment, while `claude -p` uses one without asking.
fun startScript(agent: AgentDefinition, runFolder: String, directory: String, choice: Choice = Choice(), promptPath: String = "$runFolder/$PROMPT_FILE"): String {
  val command = agent.command(runFolder, choice).joinToString(" ", transform = ::shellQuoted)
  return "#!/bin/sh\ncd ${shellQuoted(directory)} || exit 1\n${agent.exports()}exec $command \"\$(cat ${shellQuoted(promptPath)})\"\n"
}

private val VARIABLE_NAME = Regex("[A-Z_][A-Z0-9_]*")

// export lines rather than `NAME=value exec ...`: shells differ on whether an assignment before the exec builtin reaches the program.
private fun AgentDefinition.exports(): String = env.entries.joinToString("") { (name, value) ->
  require(VARIABLE_NAME.matches(name)) { "$name is not a variable name" }
  "export $name=${shellQuoted(value)}\n"
}

// The leading space keeps the line out of the history of fish, and of zsh and bash when set to: run again from the history, it would start an agent
// with a worker's permission flags outside any run until the script goes after seven days.
/** What a worker's tab types to run [script], or null when the path cannot be typed safely (see [typesQuoted]). */
fun workerInput(script: String): String? = if (typesQuoted(script)) " sh ${shellQuoted(script)}\r" else null

/** Whether [text] reads the same in single quotes in every shell: fish takes a backslash there as an escape, and a control character could end or change the line typed. */
fun typesQuoted(text: String): Boolean = text.none { it == '\\' || it < ' ' || it == '\u007F' }


/**
 * The script that resumes a worker after a restart with the rights it was started with, or null when that cannot be done safely. Only an agent
 * whose program is the app itself: for a wrapper nikol cannot tell where the resume arguments go.
 */
fun resumeScript(run: SavedRun, app: AgentApp, session: String, directory: String, agents: Map<String, AgentDefinition>): String? {
  val agent = agents[run.agent]?.takeIf { it.program == app.program } ?: return null
  val choice = Choice(run.model, run.effort)
  if (!isSessionId(session) || listOfNotNull(choice.model, choice.effort).any { !isChoiceValue(it) }) return null
  val flags = try {
    agent.flags(run.folder, choice)
  } catch (_: IllegalArgumentException) {
    return null
  }
  // Codex takes resume as a subcommand before its options, Claude Code as an option.
  val words = when (app) {
    AgentApp.CLAUDE_CODE -> listOf(agent.program) + flags + listOf("--resume", session)
    AgentApp.CODEX -> listOf(agent.program, "resume") + flags + session
  }
  return "#!/bin/sh\ncd ${shellQuoted(directory)} || exit 1\n${agent.exports()}exec ${words.joinToString(" ", transform = ::shellQuoted)}\n"
}

fun shellQuoted(text: String): String = "'" + text.replace("'", "'\\''") + "'"

// With nikol itself in the foreground, the user typed the command into the shell, and the record is left over from an agent that was suspended or killed.
// Agents run their commands without the terminal, so the agent stays in the foreground while they call nikol.
fun callerAgent(caller: TerminalInfo?): String? = caller?.takeIf { it.process != CLI_PROGRAM }?.runningAgent?.program

const val CLI_PROGRAM = "nikol"
