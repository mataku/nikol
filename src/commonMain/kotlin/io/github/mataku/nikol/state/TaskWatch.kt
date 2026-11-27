package io.github.mataku.nikol.state

import io.github.mataku.nikol.agent.AgentTask
import io.github.mataku.nikol.persist.AgentApp
import io.github.mataku.nikol.persist.AgentSessions
import io.github.mataku.nikol.persist.tabAgent

/**
 * Reads the task list of the Claude Code session in each terminal and sends a [Command.TerminalTasks] when it changes.
 * [tasks] reads the list in the directory [io.github.mataku.nikol.persist.AgentSession.tasks] names.
 * [check] reads files and must run off the store's thread, one call at a time; [send] must move the command onto it.
 */
class TaskWatch(
  private val state: () -> AppState,
  private val probe: (TerminalId) -> TerminalProbe?,
  private val sessions: AgentSessions,
  private val tasks: (list: String) -> List<AgentTask>,
  private val send: (Command) -> Unit,
) {
  private val sent = HashMap<TerminalId, Read>()

  private data class Read(val list: String?, val tasks: List<AgentTask>)

  fun check() {
    val terminals = state().terminals
    sent.keys.retainAll(terminals.keys)
    for ((id, info) in terminals) {
      val foreground = probe(id)?.foreground
      val list = foreground?.takeIf { tabAgent(info, it) == AgentApp.CLAUDE_CODE }
        ?.let { sessions.find(AgentApp.CLAUDE_CODE, it.group)?.tasks }
      val read = Read(list, list?.let(tasks).orEmpty())
      if ((sent[id] ?: NOTHING) == read) continue
      sent[id] = read
      send(Command.TerminalTasks(id, read.list, read.tasks))
    }
  }

  private companion object {
    val NOTHING = Read(null, emptyList())
  }
}
