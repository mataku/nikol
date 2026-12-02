@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.server

import io.github.mataku.nikol.server.system.nikol_send
import io.github.mataku.nikol.server.system.nikol_proc_name
import io.github.mataku.nikol.terminalserver.ControlCodec
import io.github.mataku.nikol.terminalserver.ControlMessage
import io.github.mataku.nikol.terminalserver.FrameDecoder
import io.github.mataku.nikol.terminalserver.ProtocolException
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.posix.EINTR
import platform.posix.errno
import platform.posix.read
import platform.posix.usleep

private const val READ_BUFFER = 65536
private const val PROC_NAME_BUFFER = 64
private const val SHUTDOWN_WAIT_MICROS = 3_000_000u
private const val SHUTDOWN_POLL_MICROS = 20_000u

// Ends every program when the app hangs up, as they ended with the app before the server existed; keeping them is for a later stage that reconnects.
class TerminalServer(private val control: Int, private val helper: String) {
  private val monitor = Monitor()
  private val sending = Monitor()
  private val terminals = HashMap<Int, PtyTerminal>()

  fun run() {
    val decoder = FrameDecoder()
    val buffer = ByteArray(READ_BUFFER)
    try {
      while (true) {
        val count = buffer.usePinned { read(control, it.addressOf(0), READ_BUFFER.convert()) }
        if (count < 0 && errno == EINTR) continue
        if (count <= 0) break
        decoder.push(buffer, count.toInt()).forEach(::handle)
      }
    } catch (e: ProtocolException) {
      println("nikol-terminal-server: ${e.message}")
    }
    shutDown()
  }

  private fun handle(message: ControlMessage) {
    when (message) {
      is ControlMessage.Open -> open(message)
      is ControlMessage.Resize -> terminal(message.id)?.resize(message.size)
      is ControlMessage.Close -> terminal(message.id)?.close()
      is ControlMessage.ForegroundQuery -> send(foreground(message))
      is ControlMessage.Colors -> terminal(message.id)?.setColors(message.colors)
      is ControlMessage.Opened, is ControlMessage.Exited, is ControlMessage.ForegroundAnswer -> throw ProtocolException("the app sent a server message")
    }
  }

  private fun open(message: ControlMessage.Open) {
    val id = message.id
    val terminal = PtyTerminal(
      helper,
      object : TerminalEvents {
        override fun opened(appSocket: Int, pid: Int) = send(ControlMessage.Opened(id, pid), appSocket)

        override fun exited(code: Int) {
          monitor.locked {
            terminals.remove(id)
            monitor.wakeAll()
          }
          send(ControlMessage.Exited(id, code))
        }
      },
    )
    val known = monitor.locked {
      if (id in terminals) return@locked true
      terminals[id] = terminal
      false
    }
    if (known) throw ProtocolException("terminal $id is open already")
    terminal.start(message.argv, message.environment, message.directory, message.fallbackDirectory, message.size, message.colors)
  }

  private fun foreground(query: ControlMessage.ForegroundQuery): ControlMessage.ForegroundAnswer {
    val found = terminal(query.id)?.foreground()
    val name = found?.let { (group, _) -> processName(group) }
    return if (found == null || name == null) {
      ControlMessage.ForegroundAnswer(query.request, 0, null, false)
    } else {
      ControlMessage.ForegroundAnswer(query.request, found.first, name, found.second)
    }
  }

  private fun terminal(id: Int): PtyTerminal? = monitor.locked { terminals[id] }

  private fun send(message: ControlMessage, fd: Int = -1) {
    val bytes = ControlCodec.encode(message)
    // A failed send means the app is gone; the read loop sees that and shuts the server down.
    sending.locked { bytes.usePinned { nikol_send(control, it.addressOf(0), bytes.size.convert(), fd) } }
  }

  private fun shutDown() {
    monitor.locked { terminals.values.toList() }.forEach(PtyTerminal::close)
    var waited = 0u
    while (monitor.locked { terminals.isNotEmpty() } && waited < SHUTDOWN_WAIT_MICROS) {
      usleep(SHUTDOWN_POLL_MICROS)
      waited += SHUTDOWN_POLL_MICROS
    }
  }
}

private fun processName(pid: Int): String? = memScoped {
  val buffer = allocArray<ByteVar>(PROC_NAME_BUFFER)
  if (nikol_proc_name(pid, buffer, PROC_NAME_BUFFER.convert()) <= 0) null else buffer.toKString()
}
