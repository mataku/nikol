package io.github.mataku.nikol.session

import io.github.mataku.nikol.process.localHostName
import io.github.mataku.nikol.state.TerminalEvent
import io.github.mataku.nikol.state.TerminalHost
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.PasteResult
import io.github.mataku.nikol.terminal.ReportedDirectory
import io.github.mataku.nikol.terminal.TerminalProcess
import io.github.mataku.nikol.terminal.Theme
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

class SessionHost(
  private val theme: Theme,
  private val hostName: String = localHostName(),
  private val newProcess: (directory: String?) -> TerminalProcess,
) : TerminalHost {
  private val sessions = ConcurrentHashMap<TerminalId, TerminalSession>()

  @Volatile
  private var lastSize: GridSize? = null

  override fun create(id: TerminalId, size: GridSize?, directory: ReportedDirectory?, events: (TerminalEvent) -> Unit) {
    val process = newProcess(directory?.let(::localDirectory))
    val session = TerminalSession(process, size ?: lastSize ?: GridSize.DEFAULT, theme, onResized = { lastSize = it }, events = events)
    sessions[id] = session
    session.start()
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

  private fun localDirectory(reported: ReportedDirectory): String? {
    if (!isThisMachine(reported.host)) return null
    val file = File(reported.path)
    return reported.path.takeIf { file.isAbsolute && file.isDirectory }
  }

  private fun isThisMachine(host: String): Boolean {
    if (host.isEmpty() || host.equals("localhost", ignoreCase = true)) return true
    return host.equals(hostName, ignoreCase = true) || host.equals(hostName.substringBefore('.'), ignoreCase = true)
  }
}
