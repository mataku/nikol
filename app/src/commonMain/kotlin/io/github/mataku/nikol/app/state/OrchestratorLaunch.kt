package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.persist.AgentApp
import io.github.mataku.nikol.agent.protocol.guideWith
import io.github.mataku.nikol.app.delegation.Choice
import io.github.mataku.nikol.app.delegation.DEFAULT_AGENTS
import io.github.mataku.nikol.app.delegation.RESULT_FILE
import io.github.mataku.nikol.app.delegation.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.app.delegation.Role
import io.github.mataku.nikol.app.delegation.workerAgents
import io.github.mataku.nikol.app.delegation.choiceArgs
import io.github.mataku.nikol.app.delegation.savesSession
import io.github.mataku.nikol.app.delegation.isChoiceValue
import io.github.mataku.nikol.app.delegation.promptWithResult
import io.github.mataku.nikol.app.delegation.shellQuoted
import io.github.mataku.nikol.settings.core.Settings

/** What Orchestrate with Agents types into the new tab's shell, and the files it needs in nikol's orchestrator folder, by name. */
data class OrchestratorLaunch(val input: String, val files: Map<String, String>)

sealed interface OrchestratorPlan {
  data class Ready(val launch: OrchestratorLaunch) : OrchestratorPlan

  /** Shown under Orchestrate with Agents, so that choosing it never does nothing without a word. */
  data class Refused(val reason: String) : OrchestratorPlan
}

const val ORCHESTRATOR_PROMPT_FILE = "prompt.md"
const val ORCHESTRATOR_INSTRUCTIONS_FILE = "instructions.toml"
const val ORCHESTRATOR_START_FILE = "start.sh"

// macOS passes at most 1 MiB of arguments and environment together, and escaping can make the text six times longer.
private const val MAX_CODEX_INSTRUCTIONS_BYTES = 1024 * 1024 - 64 * 1024

// The guide and the role go into the system prompt, so that the rules for handing work out hold from the first task;
// a first message instead would be taken as a task, and the agent would answer it.
// Each word typed into the shell is quoted, and the model and the effort are checked, since the line goes to the user's own shell.
fun orchestratorLaunch(settings: Settings, role: Role?, folder: String): OrchestratorPlan {
  orchestratorProblem(role)?.let { return OrchestratorPlan.Refused(it) }
  val app = orchestratorApp(role) ?: return OrchestratorPlan.Refused(orchestratorSummary(role))
  val prompt = guideWith(role?.instructions)
  val args = orchestratorArgs(app, role)
  return when (app) {
    AgentApp.CLAUDE_CODE -> OrchestratorPlan.Ready(
      OrchestratorLaunch(
        // The program is left bare, so that the line reads as the user would type it; it is nikol's own word, not a value from a file.
        input = claudeWords(args, folder).let { (listOf(it.first()) + it.drop(1).map(::shellQuoted)).joinToString(" ") } + "\r",
        files = mapOf(ORCHESTRATOR_PROMPT_FILE to prompt),
      ),
    )
    // Codex takes developer instructions only as a value, so a script under /bin/sh reads them from a file: typed into fish or zsh, the text would need each shell's quoting.
    AgentApp.CODEX -> {
      val instructions = codexInstructions(prompt)
        ?: return OrchestratorPlan.Refused("roles/$ORCHESTRATOR_ROLE.md is too long to pass to Codex")
      OrchestratorPlan.Ready(
        OrchestratorLaunch(
          input = "sh ${shellQuoted(codexScript(folder))}\r",
          files = mapOf(
            ORCHESTRATOR_PROMPT_FILE to prompt,
            ORCHESTRATOR_INSTRUCTIONS_FILE to instructions,
            ORCHESTRATOR_START_FILE to "#!/bin/sh\nexec ${codexWords(args).joinToString(" ", transform = ::shellQuoted)} ${codexInstructionsArgument(folder)}\n",
          ),
        ),
      )
    }
  }
}

// The default definition, as the program typed is always the bare default one, whatever the settings point the workers' claude at.
internal fun orchestratorArgs(app: AgentApp, role: Role?): List<String> =
  DEFAULT_AGENTS[app.program]?.choiceArgs(Choice(role?.model?.trim(), role?.effort?.trim())).orEmpty()

/** [prompt] as Codex reads it from a file, or null when it is too long to pass. */
internal fun codexInstructions(prompt: String): String? = tomlString(prompt).takeIf { it.encodeToByteArray().size <= MAX_CODEX_INSTRUCTIONS_BYTES }

/** The value of Codex's `-c` in a script under /bin/sh, read from the instructions file in [folder]. */
internal fun codexInstructionsArgument(folder: String): String = "\"developer_instructions=\$(cat ${shellQuoted("$folder/$ORCHESTRATOR_INSTRUCTIONS_FILE")})\""

// Refused rather than left out, as a worker's role is: starting on the agent's own default would hide a mistake in the role.
internal fun orchestratorProblem(role: Role?): String? {
  val values = listOfNotNull(role?.model?.trim(), role?.effort?.trim()).filter { it.isNotEmpty() }
  return if (values.all(::isChoiceValue)) null
  else "roles/${role?.name ?: ORCHESTRATOR_ROLE}.md has a model or an effort Nikol does not pass on; use letters, digits and . _ : / [ ] -"
}

private fun claudeWords(args: List<String>, folder: String): List<String> =
  listOf(AgentApp.CLAUDE_CODE.program) + args + listOf("--append-system-prompt-file", "$folder/$ORCHESTRATOR_PROMPT_FILE")

private fun codexWords(args: List<String>): List<String> = listOf(AgentApp.CODEX.program) + args + "-c"

private fun codexScript(folder: String): String = "$folder/$ORCHESTRATOR_START_FILE"

/** How Orchestrate with Agents starts each agent, for the settings, from the same words the launch uses; [folder] is shown as given. */
fun orchestratorLines(settings: Settings, folder: String): List<String> {
  fun shownArgs(app: AgentApp) = DEFAULT_AGENTS[app.program]?.choiceArgs(Choice("<model>", "<effort>")).orEmpty()
  return listOf(
    "Claude Code: ${claudeWords(shownArgs(AgentApp.CLAUDE_CODE), folder).joinToString(" ")}",
    "Codex: sh ${codexScript(folder)}, which runs ${codexWords(shownArgs(AgentApp.CODEX)).joinToString(" ")} " +
      "developer_instructions=\"\$(cat $folder/$ORCHESTRATOR_INSTRUCTIONS_FILE)\"",
  )
}

/** What nikol puts around the task in a worker's prompt, for the settings, from the same text the launch uses. */
fun workerPromptLines(): List<String> = listOf(
  "Before the task: the role's instructions, when the agent names a role",
  "After the task: " + promptWithResult("", "<run folder>/$RESULT_FILE").trim(),
)

/** What nikol adds when an agent starts a worker, for the settings; taken from the definitions so that it cannot drift from them. */
fun workerLines(settings: Settings): List<String> = settings.workerAgents().entries.sortedBy { it.key }.flatMap { (name, agent) ->
  val flags = agent.writableDirFlag?.let { listOf(it, "<run folder>") }.orEmpty() + agent.args +
    agent.settingsFlag?.takeIf { it.isNotEmpty() }?.let { listOf(it, "<settings that allow writing its report>") }.orEmpty() + agent.choiceArgs(Choice("<model>", "<effort>"))
  val resumed = when (AgentApp.entries.firstOrNull { it.program == agent.program }) {
    AgentApp.CLAUDE_CODE -> listOf(agent.program) + flags + listOf("--resume", "<session>")
    AgentApp.CODEX -> listOf(agent.program, "resume") + flags + "<session>"
    null -> null
  }
  val variables = agent.env.entries.joinToString("") { (variable, value) -> "$variable=$value " }
  val shownResume = resumed?.takeIf { agent.savesSession }?.let { "$name, resumed after Nikol restarts: $variables${it.joinToString(" ")}" }
  listOfNotNull("$name: $variables${(listOf(agent.program) + flags).joinToString(" ")}", shownResume)
}

// Codex reads a -c value as TOML first, so the text is a TOML string: plain text that happened to parse as TOML would change.
fun tomlString(text: String): String = buildString {
  append('"')
  for (char in text) {
    when {
      char == '"' -> append("\\\"")
      char == '\\' -> append("\\\\")
      char == '\n' -> append("\\n")
      char == '\t' -> append("\\t")
      char < ' ' || char == '\u007F' -> append("\\u").append(char.code.toString(16).padStart(4, '0'))
      else -> append(char)
    }
  }
  append('"')
}

/** Where the orchestrator's role is read and its launch files are written; outside common code, since both are file system work. */
interface OrchestratorFiles {
  /** nikol's own folder for the files, never a folder of the agent's. */
  val folder: String

  fun read(): Role?

  /** False when the files could not be written, and then no tab opens. */
  fun write(files: Map<String, String>): Boolean

  companion object {
    val NONE = object : OrchestratorFiles {
      override val folder = ""

      override fun read(): Role? = null

      override fun write(files: Map<String, String>) = false
    }
  }
}
