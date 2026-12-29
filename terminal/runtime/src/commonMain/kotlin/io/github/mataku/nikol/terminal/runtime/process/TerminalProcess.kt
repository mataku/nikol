package io.github.mataku.nikol.terminal.runtime.process

import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.settings.core.terminal.Theme

data class Foreground(val group: Int, val name: String, val isShell: Boolean)

interface TerminalProcess {
  fun start(size: GridSize, listener: Listener)

  /** Must not block: libghostty-vt replies are written from the thread that reads the output. */
  fun write(bytes: ByteArray)

  /**
   * Writes the terminal's answer to a query in the output, such as a cursor position report. Must not block either.
   * A process may drop it while earlier input waits: output can ask faster than the program reads, and answers then pile up without end.
   */
  fun reply(bytes: ByteArray) = write(bytes)

  fun resize(size: GridSize)

  fun resize(size: GridSize, cellWidth: Int, cellHeight: Int) = resize(size)

  fun setTheme(theme: Theme) = Unit

  /** The id the terminal server knows the terminal by, to connect to it again after the app restarts; null when nothing outlives the app. */
  fun liveId(): String? = null

  fun close()

  /** May be called from any thread. */
  fun foreground(): Foreground?

  /** May be called from any thread. */
  fun directory(): String?

  /** Null before the process starts and after it ends. May be called from any thread. */
  fun processId(): Int?

  interface Listener {
    /** [buffer] is only valid during the call. */
    fun onOutput(buffer: ByteArray, length: Int)

    fun onExit(code: Int)
  }
}
