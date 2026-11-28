package io.github.mataku.nikol.session

import io.github.mataku.nikol.state.TerminalEvent
import io.github.mataku.nikol.state.TerminalHost
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalProbe
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.PasteResult
import io.github.mataku.nikol.terminal.TerminalProcess
import io.github.mataku.nikol.terminal.Theme
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

class SessionHost(
  @Volatile private var theme: Theme,
  private val newProcess: (directory: String?) -> TerminalProcess,
) : TerminalHost {
  private val sessions = ConcurrentHashMap<TerminalId, TerminalSession>()

  @Volatile
  private var lastSize: GridSize? = null

  override fun create(id: TerminalId, size: GridSize?, directory: String?, input: String?, events: (TerminalEvent) -> Unit) {
    val process = newProcess(directory?.takeIf(::isDirectory))
    val session = TerminalSession(process, size ?: lastSize ?: GridSize.DEFAULT, theme, onResized = { lastSize = it }, events = events)
    sessions[id] = session
    session.start()
    if (input != null) session.input(input.encodeToByteArray())
  }

  override fun close(id: TerminalId) {
    sessions[id]?.close()
  }

  override fun release(id: TerminalId) {
    sessions.remove(id)?.release()
  }

  override fun selectedText(id: TerminalId): String? = sessions[id]?.selectedText()

  override fun paste(id: TerminalId, text: String, allowUnsafe: Boolean): PasteResult =
    sessions[id]?.paste(text, allowUnsafe) ?: PasteResult.NOTHING

  override fun probe(id: TerminalId): TerminalProbe? = sessions[id]?.probe()

  override fun setTheme(theme: Theme) {
    this.theme = theme
    sessions.values.forEach { it.setTheme(theme) }
  }

  fun session(id: TerminalId): TerminalSession? = sessions[id]

  fun checkForegrounds() = sessions.values.forEach(TerminalSession::checkForeground)

  // A timer rather than a check on each output: a program that prints nothing, such as sleep, would keep the old name until it ends.
  fun watchForegrounds(intervalMillis: Long) {
    thread(name = "foreground-watch", isDaemon = true) {
      while (true) {
        Thread.sleep(intervalMillis)
        checkForegrounds()
      }
    }
  }

  private fun isDirectory(path: String): Boolean {
    val file = File(path)
    return file.isAbsolute && file.isDirectory
  }
}
