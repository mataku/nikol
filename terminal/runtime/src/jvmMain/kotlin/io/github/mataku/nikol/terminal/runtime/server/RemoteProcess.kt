package io.github.mataku.nikol.terminal.runtime.server

import io.github.mataku.nikol.platform.process.Libc
import io.github.mataku.nikol.platform.process.ProcessPlatform
import io.github.mataku.nikol.platform.process.ServerLibc
import io.github.mataku.nikol.terminal.runtime.process.Foreground
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.process.TerminalProcess
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.protocol.EventLog
import io.github.mataku.nikol.terminal.protocol.EventLogCodec
import io.github.mataku.nikol.terminal.protocol.ProtocolException
import io.github.mataku.nikol.terminal.protocol.TerminalColors
import io.github.mataku.nikol.terminal.protocol.ControlMessage
import io.github.mataku.nikol.terminal.protocol.WindowSize
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val READ_BUFFER = 65536
private const val WRITER_JOIN_MILLIS = 1000L

// Far above any real terminal's snapshot (10 MB of scrollback and 64 MiB of images), and small enough that a bad length is refused rather than allocated.
private const val MAX_SNAPSHOT_BYTES = 256 * 1024 * 1024
private const val ATTACH_TIMEOUT_MILLIS = 10_000L
private const val SNAPSHOT_TIMEOUT_MILLIS = 10_000L
private const val MAX_EVENT_BYTES = 4 * 1024 * 1024

class RemoteProcess(
  private val client: TerminalServerClient,
  private val argv: List<String>,
  private val environment: Map<String, String>,
  private val directory: String? = null,
  private val fallbackDirectory: String? = null,
) : TerminalProcess {
  /** A running terminal the app connected to again, with its [snapshot] to build the view from, or [Ended] when it is gone. */
  sealed interface Attachment {
    class Running(val process: RemoteProcess, val snapshot: ByteArray, val events: EventLog) : Attachment

    class Ended(val code: Int) : Attachment
  }

  private val platform = ProcessPlatform.current
  private val lock = Any()
  private val pending = LinkedBlockingQueue<ByteArray>()
  private val stop = ByteArray(0)

  @Volatile internal var afterSend: (Int) -> Unit = {}
  private var id = 0
  private var pid = -1
  private var socket = -1
  private var live: String? = null
  private var attachedEarly = false

  // Set by leave: a socket that arrives after it belongs to no tab.
  private var left = false

  private var listener: TerminalProcess.Listener? = null
  private var outputEnded = false
  private var exitCode: Int? = null
  private var reported = false
  private var colors = TerminalColors(0, 0, 0, IntArray(TerminalColors.PALETTE_SIZE))
  private var cellWidth = 0
  private var cellHeight = 0

  override fun start(size: GridSize, listener: TerminalProcess.Listener) {
    val attached = synchronized(lock) {
      this.listener = listener
      attachedEarly
    }
    if (attached) {
      startThreads()
      reportExit()
      return
    }
    val id = client.register(
      object : TerminalServerClient.Terminal {
        override fun opened(pid: Int, socket: Int, live: String, snapshotBytes: Int, eventBytes: Int) {
          connected(pid, socket, live)
          startThreads()
        }

        override fun exited(code: Int) = ended(code)
      },
    )
    val (colors, cellWidth, cellHeight) = synchronized(lock) {
      this.id = id
      Triple(colors, cellWidth, cellHeight)
    }
    val open = ControlMessage.Open(id, WindowSize(size.cols, size.rows, cellWidth, cellHeight), argv, environment.map { "${it.key}=${it.value}" }, directory, fallbackDirectory, colors)
    client.send(open)
  }

  override fun write(bytes: ByteArray) {
    if (bytes.isEmpty()) return
    pending.put(bytes.copyOf())
  }

  // The server answers every query from its own copy of the terminal, so the app's answers would reach the program twice.
  override fun reply(bytes: ByteArray) = Unit

  override fun resize(size: GridSize) = resize(size, 0, 0)

  // Kept before the start too, for Open, as setTheme keeps the colors.
  override fun resize(size: GridSize, cellWidth: Int, cellHeight: Int) {
    val id = synchronized(lock) {
      this.cellWidth = cellWidth
      this.cellHeight = cellHeight
      id
    }
    if (id != 0) client.send(ControlMessage.Resize(id, WindowSize(size.cols, size.rows, cellWidth, cellHeight)))
  }

  override fun setTheme(theme: Theme) {
    val colors = TerminalColors(theme.foreground, theme.background, theme.cursor, theme.palette())
    val id = synchronized(lock) {
      this.colors = colors
      id
    }
    if (id != 0) client.send(ControlMessage.Colors(id, colors))
  }

  override fun close() {
    val id = synchronized(lock) { id.takeIf { exitCode == null } } ?: return
    if (id != 0) client.send(ControlMessage.Close(id))
  }

  override fun foreground(): Foreground? {
    val id = synchronized(lock) { id.takeIf { pid >= 0 } } ?: return null
    val answer = client.foreground(id) ?: return null
    return Foreground(answer.group, answer.name ?: return null, answer.isShell)
  }

  override fun directory(): String? {
    val pid = synchronized(lock) { pid }
    return if (pid < 0) null else platform.directory(pid)
  }

  override fun processId(): Int? = synchronized(lock) { pid.takeIf { it >= 0 } }

  override fun liveId(): String? = synchronized(lock) { live }

  /** Lets go of an attached terminal that was never started, without ending its program, which the server keeps for a later app. */
  fun leave() {
    val (id, leftover) = synchronized(lock) {
      left = true
      id to socket.also { socket = -1 }
    }
    client.forget(id)
    if (leftover >= 0) Libc.close.invoke(leftover) as Int
  }

  /**
   * Takes the terminal's [socket], unless [leave] came first, as when an attach timed out just before its answer arrived:
   * then the socket is closed at once, which the server takes as the app leaving the terminal, and its program runs on.
   */
  internal fun connected(pid: Int, socket: Int, live: String): Boolean {
    val taken = synchronized(lock) {
      if (!left) {
        this.pid = pid
        this.socket = socket
        this.live = live
      }
      !left
    }
    if (!taken) Libc.close.invoke(socket) as Int
    return taken
  }

  private fun startThreads() {
    val (listener, socket) = synchronized(lock) { checkNotNull(listener) to socket }
    if (socket < 0) return
    thread(name = "terminal-read", isDaemon = true) {
      val writer = thread(name = "terminal-write", isDaemon = true) { writeLoop(socket) }
      readLoop(socket, listener)
      pending.put(stop)
      writer.join(WRITER_JOIN_MILLIS)
      // Closing under a blocked writer could hit a descriptor number that was already reused, so a stuck writer keeps it.
      if (!writer.isAlive) Libc.close.invoke(socket) as Int
      synchronized(lock) { outputEnded = true }
      reportExit()
    }
  }

  private fun ended(code: Int) {
    val opened = synchronized(lock) {
      exitCode = code
      pid = -1
      socket >= 0
    }
    if (!opened) synchronized(lock) { outputEnded = true }
    reportExit()
  }

  // The exit waits for the end of the output too, so that the last output still reaches the terminal before it is reported gone.
  private fun reportExit() {
    val (listener, code) = synchronized(lock) {
      val code = exitCode
      if (reported || !outputEnded || code == null) return
      reported = true
      listener to code
    }
    pending.put(stop)
    listener?.onExit(code)
  }

  // Before start: the snapshot must be read in full before any output, and the session that draws it is built from it.
  private fun attach(live: String, size: GridSize, theme: Theme): Attachment {
    setTheme(theme)
    val opened = CompletableFuture<Triple<Int?, Int?, Int?>>()
    val colors = synchronized(lock) { colors }
    val id = client.attach(
      object : TerminalServerClient.Terminal {
        override fun opened(pid: Int, socket: Int, live: String, snapshotBytes: Int, eventBytes: Int) {
          connected(pid, socket, live)
          opened.complete(Triple(snapshotBytes, eventBytes, null))
        }

        override fun exited(code: Int) {
          if (!opened.complete(Triple(null, null, code))) ended(code)
        }
      },
      live,
      WindowSize(size.cols, size.rows, 0, 0),
      colors,
    )
    synchronized(lock) { this.id = id }
    val answer = try {
      opened.get(ATTACH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
    } catch (_: Exception) {
      null
    }
    answer?.third?.let { return Attachment.Ended(it) }
    val socket = synchronized(lock) { socket }
    // A server that stops in the middle of the snapshot would otherwise hold this thread, and with it the restore of every later tab, until it exits.
    ServerLibc.receiveTimeout(socket, SNAPSHOT_TIMEOUT_MILLIS)
    val snapshot = answer?.first?.takeIf { it in 0..MAX_SNAPSHOT_BYTES }?.let { readFully(socket, it) }
    val events = answer?.second?.takeIf { it in 0..MAX_EVENT_BYTES }?.let { readFully(socket, it) }?.let { bytes ->
      try {
        EventLogCodec.decode(bytes)
      } catch (_: ProtocolException) {
        null
      }
    }
    // Left without a Close: the program is the user's, kept for a tab, and the server takes the closed socket as the app leaving it.
    if (snapshot == null || events == null) {
      leave()
      return Attachment.Ended(TerminalServerClient.SERVER_GONE)
    }
    ServerLibc.receiveTimeout(socket, 0)
    synchronized(lock) { attachedEarly = true }
    return Attachment.Running(this, snapshot, events)
  }

  private fun readFully(socket: Int, length: Int): ByteArray? = Arena.ofConfined().use { arena ->
    val native = arena.allocate(maxOf(length, 1).toLong())
    var done = 0L
    while (done < length) {
      val count = Libc.read.invoke(socket, native.asSlice(done), length - done) as Long
      if (count <= 0) return null
      done += count
    }
    native.asSlice(0, length.toLong()).toArray(JAVA_BYTE)
  }

  private fun readLoop(socket: Int, listener: TerminalProcess.Listener) = Arena.ofConfined().use { arena ->
    val native = arena.allocate(READ_BUFFER.toLong())
    val buffer = ByteArray(READ_BUFFER)
    while (true) {
      val count = Libc.read.invoke(socket, native, READ_BUFFER.toLong()) as Long
      if (count <= 0) break
      MemorySegment.copy(native, JAVA_BYTE, 0, buffer, 0, count.toInt())
      listener.onOutput(buffer, count.toInt())
    }
  }

  private fun writeLoop(socket: Int) {
    while (true) {
      val bytes = pending.take()
      if (bytes === stop) return
      val written = TerminalServerClient.writeAll(socket, bytes)
      if (!written) return
      afterSend(bytes.size)
    }
  }

  companion object {
    /** Connects to the server's terminal [live] again, for a tab restored at launch. */
    fun attach(client: TerminalServerClient, live: String, size: GridSize, theme: Theme): Attachment =
      RemoteProcess(client, emptyList(), emptyMap()).attach(live, size, theme)
  }
}
