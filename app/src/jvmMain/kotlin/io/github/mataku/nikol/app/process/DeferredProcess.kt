package io.github.mataku.nikol.app.process

import io.github.mataku.nikol.app.terminal.Foreground
import io.github.mataku.nikol.app.terminal.GridSize
import io.github.mataku.nikol.app.terminal.TerminalProcess
import io.github.mataku.nikol.settings.core.terminal.Theme
import kotlin.concurrent.thread

private const val CHOOSE_FAILED = 127

// As much as PtyProcess lets wait, so that a flood of queries while the process is chosen cannot fill the heap either.
private const val MAX_WAITING_REPLY_BYTES = 1L shl 20

// Not chosen in the caller, the UI thread: finding the terminal server can wait for one that is busy or starting, and a spawn's chdir into a folder on a mount that stopped answering waits until the mount times out.
class DeferredProcess(private val choose: () -> TerminalProcess) : TerminalProcess {
  private val lock = Any()
  private var process: TerminalProcess? = null
  private var failed = false
  private val waiting = ArrayList<(TerminalProcess) -> Unit>()
  private var waitingReplyBytes = 0L
  private var size: GridSize? = null
  private var theme: Theme? = null
  private var cellSize: Pair<Int, Int>? = null

  // A resize before the process is chosen only marks that one came: queued, each would be replayed after the start, taking the program back through sizes it has left.
  private var resizeWaiting = false
  private var startedSize: GridSize? = null
  private var startedCell: Pair<Int, Int>? = null

  override fun start(size: GridSize, listener: TerminalProcess.Listener) {
    synchronized(lock) { this.size = size }
    thread(name = "terminal-launch", isDaemon = true) {
      val chosen = try {
        choose().also { chosen ->
          val (latestSize, latestTheme, latestCell) = synchronized(lock) {
            resizeWaiting = false
            startedSize = this.size
            startedCell = cellSize
            Triple(checkNotNull(this.size), theme, cellSize)
          }
          latestTheme?.let(chosen::setTheme)
          latestCell?.let { (width, height) -> chosen.resize(latestSize, width, height) }
          chosen.start(latestSize, listener)
        }
      } catch (e: Exception) {
        System.err.println("nikol: cannot start a terminal: ${e.message}")
        synchronized(lock) {
          failed = true
          waiting.clear()
        }
        listener.onExit(CHOOSE_FAILED)
        return@thread
      }
      passOn(chosen)
    }
  }

  // Passed on outside the lock, since a call may wait on the program; calls that come meanwhile join the list until it is empty.
  private fun passOn(chosen: TerminalProcess) {
    while (true) {
      val calls = synchronized(lock) {
        val resize = latestResize()
        if (waiting.isEmpty() && resize == null) {
          process = chosen
          return
        }
        waitingReplyBytes = 0
        (waiting.toList() + listOfNotNull(resize)).also { waiting.clear() }
      }
      calls.forEach { it(chosen) }
    }
  }

  // Under the lock: the size and cells the program does not have yet, as one call, or null when it has them.
  private fun latestResize(): ((TerminalProcess) -> Unit)? {
    if (!resizeWaiting) return null
    resizeWaiting = false
    val size = checkNotNull(size)
    val cell = cellSize
    if (size == startedSize && cell == startedCell) return null
    startedSize = size
    startedCell = cell
    return { process -> if (cell == null) process.resize(size) else process.resize(size, cell.first, cell.second) }
  }

  private fun resizeNowOrLater(size: GridSize, cell: Pair<Int, Int>?): TerminalProcess? = synchronized(lock) {
    this.size = size
    if (cell != null) cellSize = cell
    process ?: run {
      if (!failed) resizeWaiting = true
      null
    }
  }

  // The call is made only when it has to wait, so that once the process is there, input and pastes pass on without a copy.
  private inline fun later(call: () -> (TerminalProcess) -> Unit): TerminalProcess? = synchronized(lock) {
    process ?: run {
      if (!failed) waiting += call()
      null
    }
  }

  override fun write(bytes: ByteArray) {
    later {
      val copy = bytes.copyOf()
      return@later { it.write(copy) }
    }?.write(bytes)
  }

  override fun reply(bytes: ByteArray) {
    val ready = synchronized(lock) {
      process ?: run {
        if (!failed && waitingReplyBytes + bytes.size <= MAX_WAITING_REPLY_BYTES) {
          waitingReplyBytes += bytes.size
          val copy = bytes.copyOf()
          waiting += { it.reply(copy) }
        }
        null
      }
    }
    ready?.reply(bytes)
  }

  override fun resize(size: GridSize) {
    resizeNowOrLater(size, cell = null)?.resize(size)
  }

  override fun resize(size: GridSize, cellWidth: Int, cellHeight: Int) {
    resizeNowOrLater(size, cellWidth to cellHeight)?.resize(size, cellWidth, cellHeight)
  }

  override fun setTheme(theme: Theme) {
    synchronized(lock) { this.theme = theme }
    later { { it.setTheme(theme) } }?.setTheme(theme)
  }

  override fun close() {
    later { { it.close() } }?.close()
  }

  override fun liveId(): String? = current()?.liveId()

  override fun foreground(): Foreground? = current()?.foreground()

  override fun directory(): String? = current()?.directory()

  override fun processId(): Int? = current()?.processId()

  private fun current(): TerminalProcess? = synchronized(lock) { process }
}
