package io.github.mataku.nikol.app.lens

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.app.persist.AgentSessions
import io.github.mataku.nikol.app.persist.tabAgent
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.runningAgent
import io.github.mataku.nikol.terminal.runtime.process.Foreground

/**
 * Session ids of the agents in terminals, for the lenses' state. Called on the lenses' thread, since a lookup reads the agents' files.
 * A result is kept until the terminal's foreground process or agent records change: the state changes with every turn of a title spinner,
 * and asking the system for the foreground process on each of those would cost system calls for every agent's terminal.
 * A new session (Claude Code's /clear, for one) comes with a new status report, and a new process with a new foreground.
 */
class LensSessions(private val foregroundOf: (TerminalId) -> Foreground?, private val sessions: AgentSessions) {
  private data class Key(val process: String, val isShell: Boolean, val records: AgentRecords)

  private val found = mutableMapOf<TerminalId, Pair<Key, String?>>()

  /** Forgets terminals that are gone. */
  fun retain(ids: Set<TerminalId>) {
    found.keys.retainAll(ids)
  }

  fun sessionOf(id: TerminalId, info: TerminalInfo): String? {
    if (info.runningAgent == null) {
      found.remove(id)
      return null
    }
    val key = Key(info.process, info.foregroundIsShell, info.agent)
    found[id]?.takeIf { it.first == key }?.let { return it.second }
    val foreground = foregroundOf(id)
    val app = tabAgent(info, foreground)
    val session = if (foreground == null || app == null) null else sessions.find(app, foreground.group)?.id
    found[id] = key to session
    return session
  }
}
