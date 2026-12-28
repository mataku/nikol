@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.terminal.server

import io.github.mataku.nikol.terminal.server.system.nikol_accept
import io.github.mataku.nikol.terminal.server.system.nikol_clear_read_timeout
import io.github.mataku.nikol.terminal.server.system.nikol_listen
import io.github.mataku.nikol.terminal.server.system.nikol_parent
import io.github.mataku.nikol.terminal.server.system.nikol_peer
import io.github.mataku.nikol.terminal.server.system.nikol_proc_name
import io.github.mataku.nikol.terminal.server.system.nikol_random
import io.github.mataku.nikol.terminal.server.system.nikol_send
import io.github.mataku.nikol.terminal.server.vt.ghostty_version
import io.github.mataku.nikol.terminal.protocol.ControlCodec
import io.github.mataku.nikol.terminal.protocol.ControlMessage
import io.github.mataku.nikol.terminal.protocol.Departure
import io.github.mataku.nikol.terminal.protocol.EndedTerminal
import io.github.mataku.nikol.terminal.protocol.FrameDecoder
import io.github.mataku.nikol.terminal.protocol.MAX_ANCESTORS
import io.github.mataku.nikol.terminal.protocol.PROTOCOL_VERSION
import io.github.mataku.nikol.terminal.protocol.ProtocolException
import io.github.mataku.nikol.terminal.protocol.RunningTerminal
import io.github.mataku.nikol.terminal.protocol.admits
import io.github.mataku.nikol.terminal.protocol.departure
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
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import platform.posix.EAGAIN
import platform.posix.EINTR
import platform.posix.close
import platform.posix.errno
import platform.posix.read
import platform.posix.unlink
import platform.posix.usleep

private const val READ_BUFFER = 65536
// Shorter than the 2 s an app waits for a busy server (TerminalServers.BUSY_RETRIES), so that the slot a silent peer held is free before the app gives up; the app says Hello as soon as it connects.
private val HELLO_TIMEOUT = 1.seconds
private const val PROC_NAME_BUFFER = 64
private const val SHUTDOWN_WAIT_MICROS = 3_000_000u
private const val SHUTDOWN_POLL_MICROS = 20_000u
private const val LIVE_ID_BYTES = 16
private const val FOREGROUND_POLL_MICROS = 1_000_000u

// One app at a time: a second would see every terminal of the first, and the two would answer each other's programs.
class TerminalServer(private val helper: String, private val folder: String, private val lock: Int) {
  private val monitor = Monitor()
  private val sending = Monitor()
  // In the order they were opened, which is the order hangUp lets go of them in and a test relies on.
  private val terminals = LinkedHashMap<String, PtyTerminal>()
  private val foregrounds = ForegroundEvents()

  // Exits of terminals no app was attached to, kept until an app is told in its Welcome or, when the server ends first, in the ended file.
  private val ended = ArrayList<EndedTerminal>()
  private var control = -1

  // Counts connections, so that an answer meant for an app that has gone never reaches the next one under the same terminal id.
  private var connection = 0
  private var ids = HashMap<Int, String>()
  private var keep = false
  private var stopping = false

  // Without the named socket no app could reach the programs again, so keeping them would leave them running out of reach.
  private var listening = false

  val socketPath = "$folder/terminals.sock"

  /** Serves [first], the connection the app started the server with, then later apps on the named socket, until nothing is left to serve. */
  fun run(first: Int) {
    // Taken before anything listens: an app that connected in between would be let in beside the first one, under the same connection number.
    monitor.locked { control = first }
    val listener = if (TAKES_LATER_APPS) nikol_listen(socketPath) else -1
    if (listener >= 0) {
      // Set first: an app the accept thread admits may say Keep at once.
      monitor.locked { listening = true }
      if (!startThread { accept(listener) }) {
        monitor.locked { listening = false }
        close(listener)
      }
    } else if (TAKES_LATER_APPS) {
      ServerLog.write("cannot listen at $socketPath, so programs end when the app leaves")
    }
    if (!foregrounds.start()) startThread { watchForegrounds() }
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

  // Only where kqueue cannot be had: every terminal is then looked at once a second.
  private fun watchForegrounds() {
    while (true) {
      @Suppress("SleepCall") usleep(FOREGROUND_POLL_MICROS)
      // Caught for each round: the thread ends with an exception, and every kept tab would stop following its foreground program.
      try {
        monitor.locked { terminals.values.toList() }.forEach { it.watchForeground() }
      } catch (e: Throwable) {
        ServerLog.write("cannot read the foreground programs: $e")
      }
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
      if (!startThread { serve(fd) }) {
        // Not served, so not the app: whatever the last app left stays as it was.
        monitor.locked {
          control = -1
          monitor.wakeAll()
        }
        close(fd)
      }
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
    // Counted over every read rather than each one, so that a peer sending a byte now and then cannot keep the slot either.
    val greetBy = TimeSource.Monotonic.markNow() + HELLO_TIMEOUT
    try {
      while (true) {
        val count = readSome(fd, buffer, greeted, greetBy) ?: break
        for (message in decoder.push(buffer, count)) {
          if (!greeted) {
            if (message !is ControlMessage.Hello) throw ProtocolException("the app did not say hello")
            nikol_clear_read_timeout(fd)
            greeted = true
          }
          handleOrRefuse(message)
        }
      }
    } catch (e: ProtocolException) {
      ServerLog.write("${e.message}")
    } finally {
      // Whatever ended the connection: a slot left taken would refuse every later app, and the server would wait for this one for ever.
      hangUp(fd, greeted)
    }
  }

  // The number of bytes read, or null once the connection is over, or when a peer that has not said Hello has run out of time.
  private fun readSome(fd: Int, buffer: ByteArray, greeted: Boolean, greetBy: TimeMark): Int? {
    while (true) {
      val count = buffer.usePinned { read(fd, it.addressOf(0), READ_BUFFER.convert()) }
      if (count < 0 && errno == EINTR) continue
      if (!greeted && greetBy.hasPassedNow()) {
        ServerLog.write("a peer did not say hello in time")
        return null
      }
      // Until Hello, a read wakes on its timeout to look at the clock.
      if (count < 0 && errno == EAGAIN && !greeted) continue
      return if (count <= 0) null else count.toInt()
    }
  }

  // A failure other than the app's own mistake ends only the message that met it: thrown on, it would end the server and every program with it.
  private fun handleOrRefuse(message: ControlMessage) {
    try {
      handle(message)
    } catch (e: ProtocolException) {
      throw e
    } catch (e: Throwable) {
      ServerLog.write("cannot handle ${message::class.simpleName}: $e")
      refuse(message)
    }
  }

  // The app waits for an answer to an Open or an Attach, so a failed one ends as an exit rather than leaving its tab waiting.
  // Sent also when the terminal reported an exit already: the app takes only the first Exited for an id, and never reuses one.
  private fun refuse(message: ControlMessage) {
    val (id, code) = when (message) {
      is ControlMessage.Open -> monitor.locked {
        ids.remove(message.id)?.let { terminals.remove(it) }?.let(foregrounds::remove)
        monitor.wakeAll()
        message.id to SPAWN_FAILED
      }
      // The kept program is not ended: it is the user's, and only fails to reach this app.
      is ControlMessage.Attach -> monitor.locked {
        if (ids[message.id] == message.live) ids.remove(message.id)
        message.id to UNKNOWN_TERMINAL
      }
      else -> return
    }
    send(ControlMessage.Exited(id, code))
  }

  private fun hangUp(fd: Int, greeted: Boolean) {
    val (departure, all, left) = monitor.locked {
      control = -1
      val departure = departure(greeted, keep, stopping)
      // A peer that never said Hello changed nothing, and the keep the last app left in place stays for the next.
      if (departure != Departure.NONE) {
        ids = HashMap()
        keep = false
        if (departure == Departure.CLOSE) stopping = true
      }
      monitor.wakeAll()
      Triple(departure, terminals.values.toList(), connection)
    }
    sending.locked { close(fd) }
    if (departure == Departure.NONE) return
    // First, since no Received will come: a copy kept for the app would leave a snapshot being written to it waiting for ever, holding the terminal's output.
    all.forEach { it.received(left) }
    if (departure == Departure.DETACH) all.forEach { it.detach(left) } else all.forEach(PtyTerminal::close)
  }

  private fun handle(message: ControlMessage) {
    when (message) {
      is ControlMessage.Hello -> welcome()
      is ControlMessage.Open -> open(message)
      is ControlMessage.Attach -> attach(message)
      is ControlMessage.Resize -> terminal(message.id)?.resize(message.size)
      is ControlMessage.Close -> terminal(message.id)?.close()
      is ControlMessage.Received -> terminal(message.id)?.received(monitor.locked { connection })
      is ControlMessage.ForegroundQuery -> send(foreground(message))
      is ControlMessage.Colors -> terminal(message.id)?.setColors(message.colors)
      is ControlMessage.Keep -> monitor.locked { keep = message.keep && listening }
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
    // Checked before anything is built, so that a failure to build cannot reach refuse with the id of a terminal already open.
    if (monitor.locked { id in ids }) throw ProtocolException("terminal $id is open already")
    val live = newLiveId()
    val terminal = PtyTerminal(helper, events(live), foregrounds::changed)
    val generation = monitor.locked {
      if (id in ids) return@locked null
      ids[id] = live
      terminals[live] = terminal
      connection
    } ?: throw ProtocolException("terminal $id is open already")
    // Added before the start, which may end the terminal at once, so that its exit always finds it to remove.
    foregrounds.add(terminal)
    terminal.start(message.argv, message.environment, message.directory, message.fallbackDirectory, message.size, message.colors, generation) { socket, pid ->
      if (!send(ControlMessage.Opened(id, pid, live), socket, generation)) terminal.received(generation)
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
    val started = startThread {
      val attached = terminal.attach(generation, withSnapshot = true) { socket, snapshot, events ->
        if (!send(ControlMessage.Attached(id, terminal.processId, snapshot, events), socket, generation)) terminal.received(generation)
      }
      if (!attached) send(ControlMessage.Exited(id, UNKNOWN_TERMINAL), generation = generation)
    }
    if (!started) refuse(message)
  }

  private fun events(live: String) = object : TerminalEvents {
    override fun exited(code: Int) {
      val id = monitor.locked {
        terminals.remove(live)?.let(foregrounds::remove)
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
      // Polled, only while the server ends and for three seconds at most: the monitor has no wait with a deadline.
      @Suppress("SleepCall") usleep(SHUTDOWN_POLL_MICROS)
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
