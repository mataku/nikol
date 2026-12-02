package io.github.mataku.nikol.process

import io.github.mataku.nikol.ffi.checkOk
import io.github.mataku.nikol.terminalserver.ControlCodec
import io.github.mataku.nikol.terminalserver.ControlMessage
import io.github.mataku.nikol.terminalserver.FrameDecoder
import io.github.mataku.nikol.terminalserver.ProtocolException
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private const val CONTROL_FD = 3
private const val READ_BUFFER = 65536
private const val FOREGROUND_TIMEOUT_MILLIS = 1000L

// No socket with a name: a program in a tab could connect to one and type into every other tab, while only the app holds this pair's other end.
class TerminalServerClient private constructor(private val control: Int, val serverPid: Int) {
  interface Terminal {
    fun opened(pid: Int, socket: Int)

    fun exited(code: Int)
  }

  private val terminals = ConcurrentHashMap<Int, Terminal>()
  private val answers = ConcurrentHashMap<Int, CompletableFuture<ControlMessage.ForegroundAnswer>>()
  private val ids = AtomicInteger()
  private val requests = AtomicInteger()
  private val writeLock = Any()

  @Volatile
  var isAlive = true
    private set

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
      is ControlMessage.Opened -> {
        val socket = fds.removeFirstOrNull() ?: throw ProtocolException("terminal ${message.id} came without its socket")
        val terminal = terminals[message.id]
        if (terminal == null) Libc.close.invoke(socket) as Int else terminal.opened(message.pid, socket)
      }

      is ControlMessage.Exited -> terminals.remove(message.id)?.exited(message.code)

      is ControlMessage.ForegroundAnswer -> answers.remove(message.request)?.complete(message)

      else -> throw ProtocolException("the server sent an app message")
    }
  }

  fun hangUp() {
    synchronized(writeLock) { if (isAlive) ServerLibc.shutDown(control) }
  }

  private fun ended() {
    isAlive = false
    synchronized(writeLock) { Libc.close.invoke(control) as Int }
    terminals.keys.toList().forEach { id -> terminals.remove(id)?.exited(SERVER_GONE) }
    answers.keys.toList().forEach { id -> answers.remove(id)?.complete(null) }
  }

  fun register(terminal: Terminal): Int {
    val id = ids.incrementAndGet()
    terminals[id] = terminal
    if (!isAlive) terminals.remove(id)?.exited(SERVER_GONE)
    return id
  }

  fun send(message: ControlMessage) {
    val bytes = ControlCodec.encode(message)
    val sent = synchronized(writeLock) { isAlive && writeAll(control, bytes) }
    if (!sent && message is ControlMessage.Open) terminals.remove(message.id)?.exited(SERVER_GONE)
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

    fun start(server: String, helper: String): TerminalServerClient {
      val (appSide, serverSide) = ServerLibc.pair()
      try {
        val pid = spawn(server, helper, serverSide)
        thread(name = "terminal-server-reap", isDaemon = true) {
          Arena.ofConfined().use { arena -> Libc.waitpid.invoke(pid, arena.allocate(JAVA_INT), 0) as Int }
        }
        return TerminalServerClient(appSide, pid).also { it.listen() }
      } catch (e: Throwable) {
        Libc.close.invoke(appSide) as Int
        throw e
      } finally {
        Libc.close.invoke(serverSide) as Int
      }
    }

    private fun spawn(server: String, helper: String, serverSide: Int): Int = Arena.ofConfined().use { arena ->
      val platform = ProcessPlatform.current
      val actions = arena.allocate(8, 8)
      val attributes = arena.allocate(8, 8)
      checkOk(Libc.actionsInit.invoke(actions) as Int, "file_actions_init")
      checkOk(Libc.attrInit.invoke(attributes) as Int, "spawnattr_init")
      try {
        checkOk(Libc.actionsAddDup2.invoke(actions, serverSide, CONTROL_FD) as Int, "adddup2")
        checkOk(Libc.attrSetFlags.invoke(attributes, platform.spawnFlags.toShort()) as Int, "setflags")
        checkOk(Libc.attrSetSigdefault.invoke(attributes, arena.allocateFrom(JAVA_INT, -1)) as Int, "setsigdefault")
        checkOk(Libc.attrSetSigmask.invoke(attributes, arena.allocateFrom(JAVA_INT, 0)) as Int, "setsigmask")
        val pidOut = arena.allocate(JAVA_INT)
        val argv = arena.allocate(ADDRESS, 3)
        argv.setAtIndex(ADDRESS, 0, arena.allocateFrom(server))
        argv.setAtIndex(ADDRESS, 1, arena.allocateFrom(helper))
        argv.setAtIndex(ADDRESS, 2, MemorySegment.NULL)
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
      val segment = arena.allocateFrom(JAVA_BYTE, *bytes)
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
