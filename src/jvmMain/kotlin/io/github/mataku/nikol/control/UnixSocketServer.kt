package io.github.mataku.nikol.control

import java.io.IOException
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_SHORT
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread

internal const val MAX_CONTROL_CONNECTIONS = 32

// FFM rather than the JDK's Unix-domain channels, which on macOS give neither the descriptor nor the peer's process id.
/**
 * [admits] decides from the peer's process id, before anything is read, whether the peer may talk.
 * [handle] gets the process id of the peer, one request line, and a check of whether the peer has hung up, and returns one response line.
 * Both run on a thread of their own per connection.
 */
class UnixSocketServer(
  private val path: Path,
  private val admits: (peerPid: Int) -> Boolean = { true },
  private val readTimeoutSeconds: Int = READ_TIMEOUT_SECONDS,
  private val handle: (peerPid: Int, line: String, peerGone: () -> Boolean) -> String,
) {
  private val platform = SocketPlatform.current

  @Volatile
  private var fd = -1

  @Volatile
  private var closed = false

  private val connections = Semaphore(MAX_CONTROL_CONNECTIONS)

  /** False when another process already answers on [path]. */
  fun start(): Boolean {
    if (answers(path)) return false
    Files.createDirectories(path.parent)
    Files.deleteIfExists(path)
    val bytes = path.toString().toByteArray()
    require(bytes.size <= platform.pathCapacity) { "socket path is too long: $path" }
    val socket = SocketLibc.socket.invoke(SocketLibc.AF_UNIX, SocketLibc.SOCK_STREAM, 0) as Int
    if (socket < 0) throw IOException("socket failed")
    Arena.ofConfined().use { arena ->
      val address = arena.allocate(platform.addressSize.toLong())
      platform.writeAddress(address, bytes)
      if (SocketLibc.bind.invoke(socket, address, platform.addressSize) as Int != 0) {
        SocketLibc.close.invoke(socket) as Int
        throw IOException("bind failed for $path")
      }
    }
    Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"))
    if (SocketLibc.listen.invoke(socket, BACKLOG) as Int != 0) {
      SocketLibc.close.invoke(socket) as Int
      throw IOException("listen failed for $path")
    }
    fd = socket
    thread(name = "nikol-control-accept", isDaemon = true) { acceptLoop(socket) }
    return true
  }

  fun close() {
    if (closed) return
    closed = true
    val socket = fd
    fd = -1
    if (socket < 0) return
    SocketLibc.close.invoke(socket) as Int
    Files.deleteIfExists(path)
  }

  // Waits in poll with a timeout: closing the descriptor from another thread does not wake a blocked accept on macOS.
  private fun acceptLoop(socket: Int) = Arena.ofConfined().use { arena ->
    val poll = arena.allocate(SocketLibc.POLLFD_SIZE.toLong())
    while (!closed) {
      poll.set(JAVA_INT, 0, socket)
      poll.set(JAVA_SHORT, 4, SocketLibc.POLLIN)
      poll.set(JAVA_SHORT, 6, 0)
      val ready = SocketLibc.poll.invoke(poll, 1, POLL_MILLIS) as Int
      if (closed) break
      if (ready <= 0) continue
      val client = SocketLibc.accept.invoke(socket, MemorySegment.NULL, MemorySegment.NULL) as Int
      // Out of descriptors, accept fails at once for as long as the socket stays readable.
      if (client < 0) {
        Thread.sleep(ACCEPT_RETRY_MILLIS)
        continue
      }
      if (!connections.tryAcquire()) {
        SocketLibc.close.invoke(client) as Int
        continue
      }
      thread(name = "nikol-control-connection", isDaemon = true) {
        try {
          serve(client)
        } finally {
          SocketLibc.close.invoke(client) as Int
          connections.release()
        }
      }
    }
  }

  private fun serve(client: Int) {
    Arena.ofConfined().use { arena ->
      platform.prepare(arena, client, readTimeoutSeconds)
      val pid = platform.peerProcessId(arena, client) ?: return
      if (!admits(pid)) return
      val line = readLine(arena, client) ?: return
      val response = try {
        handle(pid, line) { peerGone(client) }
      } catch (e: RuntimeException) {
        return
      }
      writeAll(arena, client, (response + "\n").toByteArray())
    }
  }

  // The peer sends nothing after its request line, so anything to read now is the end of the stream.
  private fun peerGone(client: Int): Boolean = Arena.ofConfined().use { arena ->
    val poll = arena.allocate(SocketLibc.POLLFD_SIZE.toLong())
    poll.set(JAVA_INT, 0, client)
    poll.set(JAVA_SHORT, 4, SocketLibc.POLLIN)
    poll.set(JAVA_SHORT, 6, 0)
    SocketLibc.poll.invoke(poll, 1, 0) as Int != 0
  }

  private fun readLine(arena: Arena, client: Int): String? {
    val buffer = arena.allocate(CHUNK.toLong())
    val line = java.io.ByteArrayOutputStream()
    while (line.size() <= MAX_REQUEST_BYTES) {
      val count = (SocketLibc.read.invoke(client, buffer, CHUNK.toLong()) as Long).toInt()
      if (count <= 0) return null
      val bytes = buffer.asSlice(0, count.toLong()).toArray(JAVA_BYTE)
      val newline = bytes.indexOf('\n'.code.toByte())
      if (newline >= 0) {
        line.write(bytes, 0, newline)
        return line.toString(Charsets.UTF_8)
      }
      line.write(bytes)
    }
    return null
  }

  private fun writeAll(arena: Arena, client: Int, bytes: ByteArray) {
    val buffer = arena.allocate(bytes.size.toLong())
    MemorySegment.copy(bytes, 0, buffer, JAVA_BYTE, 0, bytes.size)
    var offset = 0L
    while (offset < bytes.size) {
      val written = SocketLibc.send.invoke(client, buffer.asSlice(offset), bytes.size - offset, platform.sendFlags) as Long
      if (written <= 0) return
      offset += written
    }
  }

  private companion object {
    const val POLL_MILLIS = 500
    const val BACKLOG = 16
    const val CHUNK = 65536
    const val ACCEPT_RETRY_MILLIS = 100L
    const val READ_TIMEOUT_SECONDS = 10

    // A prompt reaches the agent as an argument, and macOS takes at most 1 MiB of arguments and environment together.
    const val MAX_REQUEST_BYTES = 2 * 1024 * 1024

    // A socket file left by a nikol that crashed refuses connections, and only then is it replaced.
    fun answers(path: Path): Boolean = try {
      SocketChannel.open(StandardProtocolFamily.UNIX).use { it.connect(UnixDomainSocketAddress.of(path)) }
      true
    } catch (_: IOException) {
      false
    }
  }
}
