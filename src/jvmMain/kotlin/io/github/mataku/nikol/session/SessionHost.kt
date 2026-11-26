package io.github.mataku.nikol.session

import io.github.mataku.nikol.state.TerminalEvent
import io.github.mataku.nikol.state.TerminalHost
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.PasteResult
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

  override fun selectedText(id: TerminalId): String? = sessions[id]?.selectedText()

  override fun paste(id: TerminalId, text: String, allowUnsafe: Boolean): PasteResult =
    sessions[id]?.paste(text, allowUnsafe) ?: PasteResult.NOTHING

  fun session(id: TerminalId): TerminalSession? = sessions[id]
}
