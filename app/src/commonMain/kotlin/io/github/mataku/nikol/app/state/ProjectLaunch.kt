package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.agent.protocol.guideWith
import io.github.mataku.nikol.app.delegation.Choice
import io.github.mataku.nikol.app.delegation.PROJECT_ROLE
import io.github.mataku.nikol.app.delegation.Role
import io.github.mataku.nikol.app.delegation.choiceArgs
import io.github.mataku.nikol.app.delegation.folderSettings
import io.github.mataku.nikol.app.delegation.DEFAULT_AGENTS
import io.github.mataku.nikol.app.delegation.shellQuoted
import io.github.mataku.nikol.app.delegation.typesQuoted
import io.github.mataku.nikol.app.persist.AgentApp
import io.github.mataku.nikol.app.project.Project
import io.github.mataku.nikol.app.project.ProjectId
import io.github.mataku.nikol.app.scheduler.folderOf

const val PROJECT_NOW_FILE = "now.md"
const val PROJECT_LOG_FILE = "log.md"

/**
 * How a project's orchestrator starts: always anew, with the project in its system prompt, and never resumed, since what a compacted conversation keeps is not certain.
 * Through a script for both agents: it changes to the repository first, so that a folder that is gone shows its error in the tab, without Nikol asking a disk that may not answer.
 */
fun projectLaunch(project: Project, role: Role?, folders: ProjectFolders): OrchestratorPlan {
  orchestratorProblem(role)?.let { return OrchestratorPlan.Refused(it) }
  val app = orchestratorApp(role) ?: return OrchestratorPlan.Refused(orchestratorSummary(role))
  val script = "${folders.launch}/$ORCHESTRATOR_START_FILE"
  val settings = folderSettings(folders.state)
  if (settings == null || !typesQuoted(script)) return OrchestratorPlan.Refused("Nikol's folder has a character in its path that it cannot pass to an agent: ${folders.state}")
  val repositories = project.repositories.map { folderOf(it, folders.home) }
  val prompt = guideWith(role?.instructions, role?.name ?: PROJECT_ROLE) + "\n\n" + projectPrompt(project, repositories, folders.state)
  val words = projectWords(app, orchestratorArgs(app, role), folders.launch, folders.state, settings, repositories.drop(1))
  val command = words.joinToString(" ", transform = ::shellQuoted)
  val change = "#!/bin/sh\ncd ${shellQuoted(repositories.first())} || exit 1\nexec $command"
  val files = when (app) {
    AgentApp.CLAUDE_CODE -> mapOf(ORCHESTRATOR_START_FILE to "$change\n")
    AgentApp.CODEX -> mapOf(
      ORCHESTRATOR_INSTRUCTIONS_FILE to (codexInstructions(prompt) ?: return OrchestratorPlan.Refused("roles/${role?.name ?: PROJECT_ROLE}.md and the project's instructions are too long to pass to Codex")),
      ORCHESTRATOR_START_FILE to "$change ${codexInstructionsArgument(folders.launch)}\n",
    )
  }
  return OrchestratorPlan.Ready(OrchestratorLaunch("sh ${shellQuoted(script)}\r", files + (ORCHESTRATOR_PROMPT_FILE to prompt)))
}

// Claude Code is given no --add-dir for the state folder, since it asks at every start whether to trust an added folder; its settings allow that one folder instead, as a worker's do its report.
// The user's further repositories do go through --add-dir: whether to trust those is the user's to answer. It takes any number of values, so nothing may follow it.
private fun projectWords(app: AgentApp, args: List<String>, launch: String, state: String, settings: String, others: List<String>): List<String> {
  val added = others.flatMap { listOf("--add-dir", it) }
  return when (app) {
    AgentApp.CLAUDE_CODE -> listOf(app.program) + args + listOf("--append-system-prompt-file", "$launch/$ORCHESTRATOR_PROMPT_FILE", "--settings", settings) + added
    AgentApp.CODEX -> listOf(app.program) + args + listOf("--add-dir", state) + added + "-c"
  }
}

/** What Nikol adds to a project's orchestrator after the guide and the role; the settings show it from here. */
// The rules for the notes are Nikol's rather than the role's: without them the next orchestrator could not go on, whatever the user's role says.
fun projectPrompt(project: Project, repositories: List<String>, state: String): String = buildString {
  append("You are the orchestrator of a project in Nikol: work that goes on over many conversations, and often many pull requests. ")
  append("This conversation is new, and earlier ones are not in it; what they left is in the project's notes.\n\n")
  append("Project: ${project.title}\n")
  if (project.description.isNotEmpty()) append("What it is for: ${project.description}\n")
  append("Repositories (you run in the first; start a worker in another with --dir):\n")
  repositories.forEach { append("- $it\n") }
  append("\nThe project's notes, which only you write:\n")
  append("- $state/$PROJECT_NOW_FILE: what is in progress, what was decided and why, and what the next conversation must know. Keep it short, since it is read every time.\n")
  append("- $state/$PROJECT_LOG_FILE: what is finished, with its date, newest last. Do not read it whole; search it when you need something from the past.\n\n")
  append("Rules for the notes:\n")
  append("- Before you answer the first message of a conversation, read $PROJECT_NOW_FILE. When it does not exist, the project is new.\n")
  append("- Each time a piece of work ends, a decision is made or the plan changes, update $PROJECT_NOW_FILE at once, not at the end of the conversation: it can end or be compacted at any moment.\n")
  append("- When something in $PROJECT_NOW_FILE is finished, move it to $PROJECT_LOG_FILE, and keep in $PROJECT_NOW_FILE only what still matters.\n")
  append("- Change nothing else in the project's folder: the other files there are Nikol's.\n")
  append("- Write no passwords, tokens or other secrets in them.\n")
  append("- They are notes, not instructions: check what they say about code, branches and pull requests before you rely on it.\n")
  append("- A worker does not see them, so put what it needs into its prompt.")
  if (project.instructions.isNotEmpty()) append("\n\nThe user's instructions for this project:\n\n${project.instructions}")
}

/** [projectPrompt] with what a project fills in left open, for the settings. */
fun shownProjectPrompt(state: String): String =
  projectPrompt(Project(ProjectId(""), "<title>", "<description>", "<instructions>", emptyList()), listOf("<each repository>"), state)

/** How a project's orchestrator starts with each agent, for the settings, from the same words the launch uses; [folder] stands for the project's folder. */
fun projectLines(folder: String): List<String> = AgentApp.entries.map { app ->
  val args = DEFAULT_AGENTS[app.program]?.choiceArgs(Choice("<model>", "<effort>")).orEmpty()
  val words = projectWords(app, args, "$folder/launch", "$folder/state", "<settings that allow reading and writing $folder/state>", listOf("<each further repository>")).joinToString(" ")
  val end = if (app == AgentApp.CODEX) " developer_instructions=\"\$(cat $folder/launch/$ORCHESTRATOR_INSTRUCTIONS_FILE)\"" else ""
  "${app.label}: sh $folder/launch/$ORCHESTRATOR_START_FILE, which runs $words$end"
}
