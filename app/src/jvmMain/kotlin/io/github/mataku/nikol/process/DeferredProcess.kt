package io.github.mataku.nikol.process

import io.github.mataku.nikol.terminal.Foreground
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.TerminalProcess
import io.github.mataku.nikol.terminal.Theme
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

  override fun start(size: GridSize, listener: TerminalProcess.Listener) {
    synchronized(lock) { this.size = size }
    thread(name = "terminal-launch", isDaemon = true) {
      val chosen = try {
        choose().also { chosen ->
          val (latestSize, latestTheme) = synchronized(lock) { checkNotNull(this.size) to theme }
          latestTheme?.let(chosen::setTheme)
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
        if (waiting.isEmpty()) {
          process = chosen
          return
        }
        waitingReplyBytes = 0
        waiting.toList().also { waiting.clear() }
      }
      calls.forEach { it(chosen) }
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
    synchronized(lock) { this.size = size }
    later { { it.resize(size) } }?.resize(size)
  }

  override fun resize(size: GridSize, cellWidth: Int, cellHeight: Int) {
    synchronized(lock) { this.size = size }
    later { { it.resize(size, cellWidth, cellHeight) } }?.resize(size, cellWidth, cellHeight)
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
