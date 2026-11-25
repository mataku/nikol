package io.github.mataku.nikol.session

import io.github.mataku.nikol.state.TerminalEvent
import io.github.mataku.nikol.state.TerminalHost
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.TerminalProcess
import io.github.mataku.nikol.terminal.Theme
import java.util.concurrent.ConcurrentHashMap

class SessionHost(private val theme: Theme, private val newProcess: () -> TerminalProcess) : TerminalHost {
  private val sessions = ConcurrentHashMap<TerminalId, TerminalSession>()

  override fun create(id: TerminalId, size: GridSize, events: (TerminalEvent) -> Unit) {
    val session = TerminalSession(newProcess(), size, theme, events)
    sessions[id] = session
    session.start()
  }

  override fun close(id: TerminalId) {
    sessions[id]?.close()
  }

  fun session(id: TerminalId): TerminalSession? = sessions[id]
}
