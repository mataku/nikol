package io.github.mataku.nikol.state

import io.github.mataku.nikol.persist.AgentApp
import io.github.mataku.nikol.run.shellQuoted
import io.github.mataku.nikol.settings.Settings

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
  SETTINGS(Command.OpenSettings),
}

const val ORCHESTRATOR_PROMPT = "Run `nikol agent-guide` and follow it whenever I ask you to hand work to another agent."

val Settings.orchestratorApp: AgentApp get() = orchestrator?.let(AgentApp::of) ?: AgentApp.CLAUDE_CODE

// Typed into the shell rather than started by nikol, so that the user sees in the tab and in the shell's history what ran.
fun launchInput(tab: NewTab, settings: Settings): String? = when (tab) {
  NewTab.Shell -> null
  is NewTab.Agent -> "${tab.app.program}\r"
  NewTab.Orchestrator -> "${settings.orchestratorApp.program} ${shellQuoted(ORCHESTRATOR_PROMPT)}\r"
}

// Nothing is highlighted when the menu opens on a click, as in a macOS menu; the arrows do not wrap, as they do not there.
fun menuStep(highlighted: Int?, by: Int, count: Int): Int = when (highlighted) {
  null -> if (by > 0) 0 else count - 1
  else -> (highlighted + by).coerceIn(0, count - 1)
}
