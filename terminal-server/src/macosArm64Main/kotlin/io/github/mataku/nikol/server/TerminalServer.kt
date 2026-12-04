@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.server

import io.github.mataku.nikol.server.system.nikol_accept
import io.github.mataku.nikol.server.system.nikol_listen
import io.github.mataku.nikol.server.system.nikol_parent
import io.github.mataku.nikol.server.system.nikol_peer
import io.github.mataku.nikol.server.system.nikol_proc_name
import io.github.mataku.nikol.server.system.nikol_random
import io.github.mataku.nikol.server.system.nikol_send
import io.github.mataku.nikol.server.vt.ghostty_version
import io.github.mataku.nikol.terminalserver.ControlCodec
import io.github.mataku.nikol.terminalserver.ControlMessage
import io.github.mataku.nikol.terminalserver.EndedTerminal
import io.github.mataku.nikol.terminalserver.FrameDecoder
import io.github.mataku.nikol.terminalserver.MAX_ANCESTORS
import io.github.mataku.nikol.terminalserver.PROTOCOL_VERSION
import io.github.mataku.nikol.terminalserver.ProtocolException
import io.github.mataku.nikol.terminalserver.RunningTerminal
import io.github.mataku.nikol.terminalserver.admits
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.posix.EINTR
import platform.posix.close
import platform.posix.errno
import platform.posix.read
import platform.posix.unlink
import platform.posix.usleep

private const val READ_BUFFER = 65536
private const val PROC_NAME_BUFFER = 64
private const val SHUTDOWN_WAIT_MICROS = 3_000_000u
private const val SHUTDOWN_POLL_MICROS = 20_000u
private const val LIVE_ID_BYTES = 16
private const val FOREGROUND_POLL_MICROS = 1_000_000u

// One app at a time: a second would see every terminal of the first, and the two would answer each other's programs.
class TerminalServer(private val helper: String, private val folder: String, private val lock: Int) {
  private val monitor = Monitor()
  private val sending = Monitor()
  private val terminals = HashMap<String, PtyTerminal>()

  // Exits of terminals no app was attached to, kept until an app is told in its Welcome or, when the server ends first, in the ended file.
  private val ended = ArrayList<EndedTerminal>()
  private var control = -1

  // Counts connections, so that an answer meant for an app that has gone never reaches the next one under the same terminal id.
  private var connection = 0
  private var ids = HashMap<Int, String>()
  private var keep = false
  private var stopping = false

  val socketPath = "$folder/terminals.sock"

  /** Serves [first], the connection the app started the server with, then later apps on the named socket, until nothing is left to serve. */
  fun run(first: Int) {
    val listener = nikol_listen(socketPath)
    if (listener >= 0) startThread { accept(listener) }
    startThread { watchForegrounds() }
    monitor.locked { control = first }
    serve(first)
    monitor.locked { while (control >= 0 || (terminals.isNotEmpty() && !stopping)) monitor.await() }
    // The folder is given up before the closed programs are waited for, so that an app launched right after a quit can start a server of its own.
    // The ended file comes first: an app finds no socket, starts a server and reads the file, all before this one could write it later.
    // Exits that come in while the programs close were closed on purpose and are not written.
    writeEnded()
    unlink(socketPath)
    close(lock)
    waitForTerminals()
  }

  private fun watchForegrounds() {
    while (true) {
      usleep(FOREGROUND_POLL_MICROS)
      monitor.locked { terminals.values.toList() }.forEach(PtyTerminal::watchForeground)
    }
  }

  private fun accept(listener: Int) {
    while (true) {
      val fd = nikol_accept(listener)
      if (fd < 0) {
        if (errno == EINTR) continue
        return
      }
      val taken = monitor.locked {
        val free = control < 0 && !stopping && admitted(fd)
        if (free) {
          control = fd
          connection++
        }
        !free
      }
      if (taken) {
        close(fd)
        continue
      }
      startThread { serve(fd) }
    }
  }

  // Call with the monitor held.
  private fun admitted(fd: Int): Boolean = memScoped {
    val pid = alloc<IntVar>()
    val sandboxed = when (nikol_peer(fd, pid.ptr)) {
      0 -> false
      1 -> true
      else -> null
    }
    val ancestors = ArrayList<Int>()
    var at = pid.value
    while (at > 1 && ancestors.size < MAX_ANCESTORS) {
      ancestors += at
      at = nikol_parent(at)
    }
    admits(sandboxed, ancestors, terminals.values.map { it.processId }.filter { it > 0 }.toSet())
  }

  private fun serve(fd: Int) {
    val decoder = FrameDecoder()
    val buffer = ByteArray(READ_BUFFER)
    var greeted = false
    try {
      while (true) {
        val count = buffer.usePinned { read(fd, it.addressOf(0), READ_BUFFER.convert()) }
        if (count < 0 && errno == EINTR) continue
        if (count <= 0) break
        for (message in decoder.push(buffer, count.toInt())) {
          if (!greeted && message !is ControlMessage.Hello) throw ProtocolException("the app did not say hello")
          greeted = true
          handle(message)
        }
      }
    } catch (e: ProtocolException) {
      println("nikol-terminal-server: ${e.message}")
    }
    hangUp(fd)
  }

  private fun hangUp(fd: Int) {
    val (kept, all) = monitor.locked {
      control = -1
      ids = HashMap()
      val kept = keep && !stopping
      keep = false
      if (!kept) stopping = true
      monitor.wakeAll()
      kept to terminals.values.toList()
    }
    sending.locked { close(fd) }
    // First, since no Received will come: a copy kept for the app would leave a snapshot being written to it waiting for ever, holding the terminal's output.
    all.forEach(PtyTerminal::received)
    if (kept) all.forEach(PtyTerminal::detach) else all.forEach(PtyTerminal::close)
  }

  private fun handle(message: ControlMessage) {
    when (message) {
      is ControlMessage.Hello -> welcome()
      is ControlMessage.Open -> open(message)
      is ControlMessage.Attach -> attach(message)
      is ControlMessage.Resize -> terminal(message.id)?.resize(message.size)
      is ControlMessage.Close -> terminal(message.id)?.close()
      is ControlMessage.Received -> terminal(message.id)?.received()
      is ControlMessage.ForegroundQuery -> send(foreground(message))
      is ControlMessage.Colors -> terminal(message.id)?.setColors(message.colors)
      is ControlMessage.Keep -> monitor.locked { keep = message.keep }
      // Only a terminal no app shows: the app attached to one closes it by its own id.
      is ControlMessage.Discard -> monitor.locked { terminals[message.live]?.takeIf { message.live !in ids.values } }?.close()
      ControlMessage.Shutdown -> monitor.locked {
        stopping = true
        terminals.values.toList()
      }.forEach(PtyTerminal::close)

      is ControlMessage.Welcome, is ControlMessage.Opened, is ControlMessage.Attached, is ControlMessage.Exited, is ControlMessage.ForegroundAnswer ->
        throw ProtocolException("the app sent a server message")
    }
  }

  private fun welcome() {
    val message = monitor.locked {
      val running = terminals.map { (live, terminal) -> RunningTerminal(live, terminal.processId) }
      val reported = ended.toList()
      ended.clear()
      ControlMessage.Welcome(PROTOCOL_VERSION, ghostty_version()?.toKString().orEmpty(), running, reported)
    }
    send(message)
  }

  private fun open(message: ControlMessage.Open) {
    val id = message.id
    val live = newLiveId()
    val terminal = PtyTerminal(helper, events(live))
    val known = monitor.locked {
      if (id in ids) return@locked true
      ids[id] = live
      terminals[live] = terminal
      false
    }
    if (known) throw ProtocolException("terminal $id is open already")
    terminal.start(message.argv, message.environment, message.directory, message.fallbackDirectory, message.size, message.colors) { socket, pid ->
      if (!send(ControlMessage.Opened(id, pid, live), socket)) terminal.received()
    }
  }

  // On a thread of its own: writing a long snapshot waits for the app to read it, and the app may first need to answer on this channel.
  private fun attach(message: ControlMessage.Attach) {
    val id = message.id
    val (terminal, endedCode, generation) = monitor.locked {
      if (id in ids) throw ProtocolException("terminal $id is open already")
      // A Received for the earlier id would let go of the copy kept for this one before the app has it.
      if (message.live in ids.values) throw ProtocolException("terminal ${message.live} is attached already")
      val found = terminals[message.live]
      if (found != null) ids[id] = message.live
      // Ended after the Welcome that listed it as running.
      val code = ended.firstOrNull { it.live == message.live }?.also { ended.remove(it) }?.code
      Triple(found, code, connection)
    }
    if (terminal == null) {
      send(ControlMessage.Exited(id, endedCode ?: UNKNOWN_TERMINAL))
      return
    }
    terminal.resize(message.size)
    terminal.setColors(message.colors)
    startThread {
      val attached = terminal.attach(withSnapshot = true) { socket, snapshot, events ->
        if (!send(ControlMessage.Attached(id, terminal.processId, snapshot, events), socket, generation)) terminal.received()
      }
      if (!attached) send(ControlMessage.Exited(id, UNKNOWN_TERMINAL), generation = generation)
    }
  }

  private fun events(live: String) = object : TerminalEvents {
    override fun exited(code: Int) {
      val id = monitor.locked {
        terminals.remove(live)
        val id = ids.entries.firstOrNull { it.value == live }?.key
        if (id == null) ended += EndedTerminal(live, code) else ids.remove(id)
        monitor.wakeAll()
        id
      }
      if (id != null) send(ControlMessage.Exited(id, code))
    }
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

  private fun terminal(id: Int): PtyTerminal? = monitor.locked { ids[id]?.let { terminals[it] } }

  /** Whether [message] went out; a failed send means the app is gone, and its read loop sees that and hangs up. */
  private fun send(message: ControlMessage, fd: Int = -1, generation: Int? = null): Boolean {
    val bytes = ControlCodec.encode(message)
    return sending.locked {
      val to = monitor.locked { control.takeIf { generation == null || generation == connection } ?: -1 }
      to >= 0 && bytes.usePinned { nikol_send(to, it.addressOf(0), bytes.size.convert(), fd) } == 0
    }
  }

  private fun waitForTerminals() {
    var waited = 0u
    while (monitor.locked { terminals.isNotEmpty() } && waited < SHUTDOWN_WAIT_MICROS) {
      usleep(SHUTDOWN_POLL_MICROS)
      waited += SHUTDOWN_POLL_MICROS
    }
  }

  private fun writeEnded() {
    val lines = monitor.locked { ended.joinToString("") { "${it.live} ${it.code}\n" } }
    if (lines.isNotEmpty()) writePrivateFile("$folder/$ENDED_FILE", lines)
  }

  companion object {
    // An app's own Exited code for a terminal the server does not know, so that the app restores the tab as after a restart.
    const val UNKNOWN_TERMINAL = -1
    const val ENDED_FILE = "ended"
  }
}

private fun newLiveId(): String = memScoped {
  val bytes = allocArray<UByteVar>(LIVE_ID_BYTES)
  nikol_random(bytes, LIVE_ID_BYTES.convert())
  buildString { for (i in 0 until LIVE_ID_BYTES) append(bytes[i].toString(16).padStart(2, '0')) }
}

internal fun processName(pid: Int): String? = memScoped {
  val buffer = allocArray<ByteVar>(PROC_NAME_BUFFER)
  if (nikol_proc_name(pid, buffer, PROC_NAME_BUFFER.convert()) <= 0) null else buffer.toKString()
}
