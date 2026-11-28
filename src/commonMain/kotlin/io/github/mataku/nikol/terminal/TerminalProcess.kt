package io.github.mataku.nikol.terminal

data class GridSize(val cols: Int, val rows: Int) {
  init {
    require(cols in 1..MAX && rows in 1..MAX) { "invalid grid size ${cols}x$rows" }
  }

  companion object {
    private const val MAX = 65535
    val DEFAULT = GridSize(80, 24)
  }
}

data class Foreground(val group: Int, val name: String, val isShell: Boolean)

interface TerminalProcess {
  fun start(size: GridSize, listener: Listener)

  /** Must not block: libghostty-vt replies are written from the thread that reads the output. */
  fun write(bytes: ByteArray)

  fun resize(size: GridSize)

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
