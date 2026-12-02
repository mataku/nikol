package io.github.mataku.nikol.process

import io.github.mataku.nikol.terminal.Foreground
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.TerminalProcess
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.terminalserver.TerminalColors
import io.github.mataku.nikol.terminalserver.ControlMessage
import io.github.mataku.nikol.terminalserver.WindowSize
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

private const val READ_BUFFER = 65536
private const val WRITER_JOIN_MILLIS = 1000L

class RemoteProcess(
  private val client: TerminalServerClient,
  private val argv: List<String>,
  private val environment: Map<String, String>,
  private val directory: String? = null,
  private val fallbackDirectory: String? = null,
) : TerminalProcess {
  private val platform = ProcessPlatform.current
  private val lock = Any()
  private val pending = LinkedBlockingQueue<ByteArray>()
  private val stop = ByteArray(0)
  private var id = 0
  private var pid = -1
  private var socket = -1
  private var listener: TerminalProcess.Listener? = null
  private var outputEnded = false
  private var exitCode: Int? = null
  private var reported = false
  private var colors = TerminalColors(0, 0, 0, IntArray(TerminalColors.PALETTE_SIZE))

  override fun start(size: GridSize, listener: TerminalProcess.Listener) {
    synchronized(lock) { this.listener = listener }
    val id = client.register(
      object : TerminalServerClient.Terminal {
        override fun opened(pid: Int, socket: Int) = attach(pid, socket)

        override fun exited(code: Int) = ended(code)
      },
    )
    val colors = synchronized(lock) {
      this.id = id
      colors
    }
    val open = ControlMessage.Open(id, WindowSize(size.cols, size.rows, 0, 0), argv, environment.map { "${it.key}=${it.value}" }, directory, fallbackDirectory, colors)
    client.send(open)
  }

  override fun write(bytes: ByteArray) {
    if (bytes.isEmpty()) return
    pending.put(bytes.copyOf())
  }

  // The server answers every query from its own copy of the terminal, so the app's answers would reach the program twice.
  override fun reply(bytes: ByteArray) = Unit

  override fun resize(size: GridSize) = resize(size, 0, 0)

  override fun resize(size: GridSize, cellWidth: Int, cellHeight: Int) {
    val id = synchronized(lock) { id }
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

  private fun attach(pid: Int, socket: Int) {
    synchronized(lock) {
      this.pid = pid
      this.socket = socket
    }
    val listener = checkNotNull(synchronized(lock) { listener })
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
    }
  }
}
