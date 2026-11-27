package io.github.mataku.nikol.mod.app

import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.persist.AgentApp
import io.github.mataku.nikol.persist.AgentSessions
import io.github.mataku.nikol.persist.tabAgent
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.runningAgent
import io.github.mataku.nikol.terminal.Foreground

/**
 * Session ids of the agents in terminals, for the mods' state. Called on the mods' thread, since a lookup reads the agents' files.
 * A result is kept until the terminal's agent records change: the state changes with every turn of a title spinner,
 * while a new session (Claude Code's /clear, for one) comes with a new status report.
 */
class ModSessions(private val foregroundOf: (TerminalId) -> Foreground?, private val sessions: AgentSessions) {
  private data class Key(val group: Int, val app: AgentApp, val records: AgentRecords)

  private val found = mutableMapOf<TerminalId, Pair<Key, String?>>()

  /** Forgets terminals that are gone. */
  fun retain(ids: Set<TerminalId>) {
    found.keys.retainAll(ids)
  }

  fun sessionOf(id: TerminalId, info: TerminalInfo): String? {
    // Checked before asking the system for the foreground process, which this runs for every terminal on every change of state.
    if (info.runningAgent == null) {
      found.remove(id)
      return null
    }
    val foreground = foregroundOf(id)
    val app = tabAgent(info, foreground)
    if (foreground == null || app == null) {
      found.remove(id)
      return null
    }
    val key = Key(foreground.group, app, info.agent)
    found[id]?.takeIf { it.first == key }?.let { return it.second }
    val session = sessions.find(app, foreground.group)?.id
    found[id] = key to session
    return session
  }
}
