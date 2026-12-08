package io.github.mataku.nikol.app.lens

import io.github.mataku.nikol.lens.runtime.TerminalHost
import io.github.mataku.nikol.app.process.PtyProcess
import io.github.mataku.nikol.app.session.TerminalSession
import io.github.mataku.nikol.app.terminal.GridSize
import io.github.mataku.nikol.settings.core.terminal.Theme

/** The terminals that lenses put in their trees, by the lens's folder name and the terminal's id. */
class LensTerminals(private val theme: () -> Theme = { Theme.DEFAULT }) : TerminalHost, AutoCloseable {
  private data class Key(val lens: String, val id: String)

  private val sessions = HashMap<Key, TerminalSession>()
  private var closed = false

  override fun retain(lens: String, ids: Set<String>, onStarted: (id: String, tty: String) -> Unit) {
    val started = ArrayList<Pair<String, String>>()
    val ended = ArrayList<TerminalSession>()
    synchronized(sessions) {
      if (closed) return
      sessions.keys.filter { it.lens == lens && it.id !in ids }.forEach { key -> sessions.remove(key)?.let(ended::add) }
      for (id in ids) {
        val key = Key(lens, id)
        if (key in sessions) continue
        // Nothing reads the terminal's input, so a program given its tty is the only reader; one that ran inside it would share the input with whatever it started.
        val process = PtyProcess(listOf(IDLE, IDLE_SECONDS), mapOf("TERM" to "xterm-256color"))
        val session = TerminalSession(process, GridSize(80, 24), theme()) {}
        session.start()
        sessions[key] = session
        process.ttyName?.let { started += id to it }
      }
    }
    ended.forEach { it.release() }
    started.forEach { (id, tty) -> onStarted(id, tty) }
  }

  fun session(lens: String, id: String): TerminalSession? = synchronized(sessions) { sessions[Key(lens, id)] }

  override fun close() {
    val ended = synchronized(sessions) {
      closed = true
      sessions.values.toList().also { sessions.clear() }
    }
    ended.forEach { it.release() }
  }

  private companion object {
    const val IDLE = "/bin/sleep"
    const val IDLE_SECONDS = "2147483647"
  }
}
