package io.github.mataku.nikol.terminal.runtime.server

import io.github.mataku.nikol.platform.control.SocketPlatform
import io.github.mataku.nikol.platform.ffi.checkOk
import io.github.mataku.nikol.platform.process.Libc
import io.github.mataku.nikol.platform.process.ProcessPlatform
import io.github.mataku.nikol.platform.process.ServerLibc
import io.github.mataku.nikol.terminal.protocol.ControlCodec
import io.github.mataku.nikol.terminal.protocol.ControlMessage
import io.github.mataku.nikol.terminal.protocol.FOLDER_HELD_EXIT
import io.github.mataku.nikol.terminal.protocol.FrameDecoder
import io.github.mataku.nikol.terminal.protocol.PROTOCOL_VERSION
import io.github.mataku.nikol.terminal.protocol.ProtocolException
import io.github.mataku.nikol.terminal.protocol.TerminalColors
import io.github.mataku.nikol.terminal.protocol.WindowSize
import io.github.mataku.nikol.terminal.runtime.vt.Vt
import java.io.File
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private const val CONTROL_FD = 3
private const val READ_BUFFER = 65536
private const val FOREGROUND_TIMEOUT_MILLIS = 1000L
private const val WELCOME_TIMEOUT_MILLIS = 5000L
private const val EXIT_TIMEOUT_MILLIS = 1000L
const val SOCKET_FILE = "terminals.sock"

/** The app's side of a terminal server, which it either started ([start]) or found running from an earlier launch ([connect]). */
class TerminalServerClient private constructor(private val control: Int, val serverPid: Int?) {
  interface Terminal {
    /** When it was attached, [snapshotBytes] of its snapshot and [eventBytes] of its EventLog come first on [socket]; none when it was opened. */
    fun opened(pid: Int, socket: Int, live: String, snapshotBytes: Int, eventBytes: Int)

    fun exited(code: Int)
  }

  sealed interface Found {
    class Running(val client: TerminalServerClient) : Found

    // Nothing listens in the folder, so a new server may take it.
    data object None : Found

    // Something listens but would not talk: another app holds it, or it refused this one. Starting a server then would take the folder from it.
    data object Busy : Found

    // A server of another version, which this app cannot read terminals from; it was told to keep them, so that leaving it ends none.
    data class OtherVersion(val protocol: Int, val vtVersion: String) : Found
  }

  class FolderHeld : IllegalStateException("another terminal server holds the folder")

  private class HungUp : IllegalStateException("the terminal server hung up")

  private val welcomed = CompletableFuture<ControlMessage.Welcome>()
  private val lives = ConcurrentHashMap<Int, String>()

  /** What the server told on connecting: its versions, the terminals it runs, and those that ended while no app was connected. */
  val welcome: ControlMessage.Welcome get() = welcomed.getNow(null) ?: EMPTY_WELCOME

  val matches: Boolean get() = welcome.protocol == PROTOCOL_VERSION && welcome.vtVersion == Vt.version

  private val terminals = ConcurrentHashMap<Int, Terminal>()
  private val answers = ConcurrentHashMap<Int, CompletableFuture<ControlMessage.ForegroundAnswer>>()
  private val ids = AtomicInteger()
  private val requests = AtomicInteger()
  private val writeLock = Any()

  // Not sent from the reader: a write that waits for the server to read would stop this side from reading what the server sends, and the server may be waiting on that.
  private val receipts = Executors.newSingleThreadExecutor { Thread(it, "terminal-server-receipts").apply { isDaemon = true } }

  @Volatile
  var isAlive = true
    private set

  /** Completes once the connection has ended and [isAlive] is false. */
  internal val gone = CompletableFuture<Unit>()

  private fun listen() = thread(name = "terminal-server-read", isDaemon = true) {
    val decoder = FrameDecoder()
    val fds = ArrayDeque<Int>()
    try {
      ServerLibc.Receiver(control, READ_BUFFER).use { receiver ->
        val buffer = ByteArray(READ_BUFFER)
        while (true) {
          val received = receiver.receive()
          if (received.count <= 0) break
          fds.addAll(received.fds)
          // Not carried on: each later Opened would take the next descriptor, which belongs to another terminal.
          if (received.truncated) throw ProtocolException("more descriptors than one read takes")
          MemorySegment.copy(receiver.buffer, JAVA_BYTE, 0, buffer, 0, received.count.toInt())
          decoder.push(buffer, received.count.toInt()).forEach { handle(it, fds) }
        }
      }
    } catch (e: ProtocolException) {
      System.err.println("nikol: the terminal server sent a bad message: ${e.message}")
    }
    fds.forEach { Libc.close.invoke(it) as Int }
    ended()
  }

  private fun handle(message: ControlMessage, fds: ArrayDeque<Int>) {
    when (message) {
      is ControlMessage.Welcome -> welcomed.complete(message)

      is ControlMessage.Opened -> {
        val socket = fds.removeFirstOrNull() ?: throw ProtocolException("terminal ${message.id} came without its socket")
        acknowledge(message.id)
        val terminal = terminals[message.id]
        if (terminal == null) Libc.close.invoke(socket) as Int else terminal.opened(message.pid, socket, message.live, 0, 0)
      }

      is ControlMessage.Attached -> {
        val socket = fds.removeFirstOrNull() ?: throw ProtocolException("terminal ${message.id} came without its socket")
        acknowledge(message.id)
        val terminal = terminals[message.id]
        val live = lives[message.id]
        if (terminal == null || live == null) Libc.close.invoke(socket) as Int else terminal.opened(message.pid, socket, live, message.snapshotBytes, message.eventBytes)
      }

      is ControlMessage.Exited -> {
        lives.remove(message.id)
        terminals.remove(message.id)?.exited(message.code)
      }

      is ControlMessage.ForegroundAnswer -> answers.remove(message.request)?.complete(message)

      else -> throw ProtocolException("the server sent an app message")
    }
  }

  // Also for a socket closed unread: until the server lets go of its copy, closing this one would not tell it the app left.
  private fun acknowledge(id: Int) {
    receipts.execute { send(ControlMessage.Received(id)) }
  }

  fun hangUp() {
    synchronized(writeLock) { if (isAlive) ServerLibc.shutDown(control) }
  }

  /** Whether the server keeps every program running once the app hangs up, rather than ending them. */
  fun keep(keep: Boolean) = send(ControlMessage.Keep(keep))

  /** Ends every program and the server with them, for a server this app cannot work with. */
  fun shutDown() = send(ControlMessage.Shutdown)

  fun attach(terminal: Terminal, live: String, size: WindowSize, colors: TerminalColors): Int {
    val id = register(terminal)
    lives[id] = live
    send(ControlMessage.Attach(id, live, size, colors))
    return id
  }

  private fun greet(): TerminalServerClient {
    listen()
    send(ControlMessage.Hello(PROTOCOL_VERSION, Vt.version))
    val welcome = try {
      welcomed.get(WELCOME_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
    } catch (e: Exception) {
      // A server that is only slow reads the Hello later; without Keep, the hang-up would then end every program kept from before.
      keep(true)
      hangUp()
      throw IllegalStateException("the terminal server did not answer", e)
    }
    if (welcome === EMPTY_WELCOME) throw HungUp()
    return this
  }

  private fun ended() {
    isAlive = false
    receipts.shutdown()
    welcomed.complete(EMPTY_WELCOME)
    synchronized(writeLock) { Libc.close.invoke(control) as Int }
    terminals.keys.toList().forEach { id -> terminals.remove(id)?.exited(SERVER_GONE) }
    answers.keys.toList().forEach { id -> answers.remove(id)?.complete(null) }
    gone.complete(Unit)
  }

  /** Stops waiting for terminal [id]: a socket the server sends for it later is closed unread, which leaves its program running. */
  fun forget(id: Int) {
    terminals.remove(id)
    lives.remove(id)
  }

  fun discard(live: String) = send(ControlMessage.Discard(live))

  fun register(terminal: Terminal): Int {
    val id = ids.incrementAndGet()
    terminals[id] = terminal
    if (!isAlive) terminals.remove(id)?.exited(SERVER_GONE)
    return id
  }

  fun send(message: ControlMessage) {
    val bytes = ControlCodec.encode(message)
    val sent = synchronized(writeLock) { isAlive && writeAll(control, bytes) }
    if (!sent && (message is ControlMessage.Open || message is ControlMessage.Attach)) terminals.remove(messageId(message))?.exited(SERVER_GONE)
  }

  fun foreground(id: Int): ControlMessage.ForegroundAnswer? {
    if (!isAlive) return null
    val request = requests.incrementAndGet()
    val answer = CompletableFuture<ControlMessage.ForegroundAnswer>()
    answers[request] = answer
    send(ControlMessage.ForegroundQuery(request, id))
    return try {
      answer.get(FOREGROUND_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)?.takeIf { it.name != null }
    } catch (_: TimeoutException) {
      answers.remove(request)
      null
    }
  }

  companion object {
    const val SERVER_GONE = 129

    private val EMPTY_WELCOME = ControlMessage.Welcome(0, "", emptyList(), emptyList())

    private fun messageId(message: ControlMessage): Int = when (message) {
      is ControlMessage.Open -> message.id
      is ControlMessage.Attach -> message.id
      else -> 0
    }

    /** Starts a server that keeps its socket in [folder], with the app's end of a socket pair as its first connection. */
    fun start(server: String, helper: String, folder: String): TerminalServerClient {
      // A server that cannot listen at its socket cannot be found again once this app leaves, and programs kept then would run on out of reach.
      // Refused here, the lookup runs the terminals inside the app, where Quit ends them.
      check(socketFits(folder)) { "the terminal server's socket path in $folder is too long" }
      // The server makes only its own folder, with mode 0700 and checked to be the user's, and exits when its parent is missing, as on a Mac where Nikol never ran.
      File(folder).parentFile?.mkdirs()
      val (appSide, serverSide) = ServerLibc.pair()
      // The server's end is closed as soon as the server holds its own copy, so that a server that exits at once, such as one that finds another holding the folder's lock, ends the connection rather than leaving greet to wait out its timeout.
      val pid = try {
        spawn(server, helper, folder, serverSide)
      } catch (e: Throwable) {
        Libc.close.invoke(appSide) as Int
        throw e
      } finally {
        Libc.close.invoke(serverSide) as Int
      }
      val exited = CompletableFuture<Int>()
      thread(name = "terminal-server-reap", isDaemon = true) {
        Arena.ofConfined().use { arena ->
          val status = arena.allocate(JAVA_INT)
          exited.complete(if (Libc.waitpid.invoke(pid, status, 0) as Int == pid) exitCode(status.get(JAVA_INT, 0)) else -1)
        }
      }
      // Not closed here when greet fails: the client's reader closes it once the connection ends, and closing it twice could close a descriptor another thread opened in between.
      return try {
        TerminalServerClient(appSide, pid).greet()
      } catch (e: HungUp) {
        // Only a hang-up waits for the exit status: a server that did not answer still runs, and waiting would add a second to its timeout.
        val code = runCatching { exited.get(EXIT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS) }.getOrNull()
        throw if (code == FOLDER_HELD_EXIT) FolderHeld() else e
      }
    }

    private fun exitCode(status: Int): Int = if (status and 0x7f == 0) (status shr 8) and 0xff else -1

    /** Looks for a server an earlier launch left running in [folder]. */
    fun find(folder: String): Found {
      val fd = ServerLibc.connect("$folder/$SOCKET_FILE") ?: return Found.None
      val client = try {
        TerminalServerClient(fd, null).greet()
      } catch (_: IllegalStateException) {
        return Found.Busy
      }
      if (client.matches) return Found.Running(client)
      client.keep(true)
      client.hangUp()
      return Found.OtherVersion(client.welcome.protocol, client.welcome.vtVersion)
    }

    fun connect(folder: String): TerminalServerClient? = (find(folder) as? Found.Running)?.client

    internal fun socketFits(folder: String, capacity: Int = SocketPlatform.current.pathCapacity): Boolean =
      "$folder/$SOCKET_FILE".toByteArray().size <= capacity

    private fun spawn(server: String, helper: String, folder: String, serverSide: Int): Int = Arena.ofConfined().use { arena ->
      val platform = ProcessPlatform.current
      val actions = arena.allocate(platform.spawnActionsSize, 8)
      val attributes = arena.allocate(platform.spawnAttributesSize, 8)
      checkOk(Libc.actionsInit.invoke(actions) as Int, "file_actions_init")
      val attributesReady = runCatching { checkOk(Libc.attrInit.invoke(attributes) as Int, "spawnattr_init") }
      if (attributesReady.isFailure) Libc.actionsDestroy.invoke(actions) as Int
      attributesReady.getOrThrow()
      try {
        checkOk(Libc.actionsAddDup2.invoke(actions, serverSide, CONTROL_FD) as Int, "adddup2")
        platform.closeOthers(actions, CONTROL_FD..CONTROL_FD)
        checkOk(Libc.attrSetFlags.invoke(attributes, platform.spawnFlags.toShort()) as Int, "setflags")
        checkOk(Libc.attrSetSigdefault.invoke(attributes, arena.allocate(platform.signalSetSize, 8).fill(-1)) as Int, "setsigdefault")
        checkOk(Libc.attrSetSigmask.invoke(attributes, arena.allocate(platform.signalSetSize, 8)) as Int, "setsigmask")
        val pidOut = arena.allocate(JAVA_INT)
        val argv = arena.allocate(ADDRESS, 4)
        argv.setAtIndex(ADDRESS, 0, arena.allocateFrom(server))
        argv.setAtIndex(ADDRESS, 1, arena.allocateFrom(helper))
        argv.setAtIndex(ADDRESS, 2, arena.allocateFrom(folder))
        argv.setAtIndex(ADDRESS, 3, MemorySegment.NULL)
        val environment = arena.allocate(ADDRESS, 1)
        environment.setAtIndex(ADDRESS, 0, MemorySegment.NULL)
        checkOk(Libc.spawn.invoke(pidOut, arena.allocateFrom(server), actions, attributes, argv, environment) as Int, "posix_spawn")
        pidOut.get(JAVA_INT, 0)
      } finally {
        Libc.actionsDestroy.invoke(actions) as Int
        Libc.attrDestroy.invoke(attributes) as Int
      }
    }

    internal fun writeAll(fd: Int, bytes: ByteArray): Boolean = Arena.ofConfined().use { arena ->
      // Copied in straight rather than through a spread, which would first copy the array again: this runs for each key typed and each mouse report.
      val segment = arena.allocate(bytes.size.toLong().coerceAtLeast(1))
      MemorySegment.copy(bytes, 0, segment, JAVA_BYTE, 0, bytes.size)
      var offset = 0L
      while (offset < bytes.size) {
        val count = Libc.write.invoke(fd, segment.asSlice(offset), bytes.size - offset) as Long
        if (count <= 0) return false
        offset += count
      }
      true
    }
  }
}
