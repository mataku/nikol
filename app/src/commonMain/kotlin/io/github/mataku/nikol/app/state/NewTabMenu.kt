package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.persist.AgentApp
import io.github.mataku.nikol.app.delegation.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.app.delegation.Role
import io.github.mataku.nikol.lens.core.visibleText

sealed interface NewTab {
  data object Shell : NewTab

  data class Agent(val app: AgentApp) : NewTab

  data object Orchestrator : NewTab
}

enum class NewTabItem(val command: Command) {
  SHELL(Command.CreateTab(NewTab.Shell)),
  CLAUDE_CODE(Command.CreateTab(NewTab.Agent(AgentApp.CLAUDE_CODE))),
  CODEX(Command.CreateTab(NewTab.Agent(AgentApp.CODEX))),
  ORCHESTRATE(Command.CreateTab(NewTab.Orchestrator)),
  SETTINGS(Command.OpenSettings(SettingsPage.ORCHESTRATION)),
}

fun orchestratorApp(role: Role?): AgentApp? {
  val agent = role?.agent ?: return AgentApp.CLAUDE_CODE
  return AgentApp.entries.firstOrNull { it.program == agent }
}

fun orchestratorSummary(role: Role?): String = orchestratorProblem(role) ?: orchestratorApp(role)?.let { "${it.label} hands work to other agents in new tabs" }
  ?: "roles/${role?.name ?: ORCHESTRATOR_ROLE}.md names ${role?.agent?.lineSequence()?.first()?.filterNot { it < ' ' }?.let(::visibleText)?.take(MAX_SHOWN_AGENT)}; the menu starts only claude or codex"

private const val MAX_SHOWN_AGENT = 40

// Typed into the shell rather than started by nikol, so that the user sees in the tab and in the shell's history what ran.
fun launchInput(tab: NewTab): String? = when (tab) {
  NewTab.Shell, NewTab.Orchestrator -> null
  is NewTab.Agent -> "${tab.app.program}\r"
}

// Nothing is highlighted when the menu opens on a click, as in a macOS menu; the arrows do not wrap, as they do not there.
fun menuStep(highlighted: Int?, by: Int, count: Int): Int = when (highlighted) {
  null -> if (by > 0) 0 else count - 1
  else -> (highlighted + by).coerceIn(0, count - 1)
}
