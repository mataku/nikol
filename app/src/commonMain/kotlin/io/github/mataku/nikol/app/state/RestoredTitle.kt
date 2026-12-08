package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.agent.AgentRow
import io.github.mataku.nikol.app.terminal.directoryName

/** The name an agent had before the restart, shown for [app] until that agent names itself again; [firstName] is the first name it gave after the restart. */
data class RestoredTitle(val title: String, val app: String, val firstName: String? = null)

fun TerminalInfo.agentRows(): List<AgentRow> = agent.agents(title, directoryName(directory), restoredTitle?.title.orEmpty())

/** The agent's name to keep across a restart: the restored one until the agent names itself again, then its own. */
val TerminalInfo.savedTitle: String?
  get() = restoredTitle?.title ?: agent.ownName(title, directoryName(directory)).ifEmpty { null }

// The first name after a restart is not taken as the agent's own: whether a resumed Claude Code sends its old topic or a generic title such as
// "Claude Code" was not checked, and the generic one would hide the restored title until the next prompt.
// The app is compared too, since a resume that fails at once may never be seen in the foreground, and the next agent typed into the tab would take the name.
fun TerminalInfo.followingRestoredTitle(before: TerminalInfo): TerminalInfo {
  val restored = restoredTitle ?: return this
  if (foregroundIsShell && !before.foregroundIsShell) return copy(restoredTitle = null)
  val app = agent.records[""]?.app
  if (!app.isNullOrEmpty() && app != restored.app) return copy(restoredTitle = null)
  val name = agent.ownName(title, directoryName(directory))
  return when {
    name.isEmpty() || name == restored.firstName -> this
    restored.firstName == null -> copy(restoredTitle = restored.copy(firstName = name))
    else -> copy(restoredTitle = null)
  }
}
