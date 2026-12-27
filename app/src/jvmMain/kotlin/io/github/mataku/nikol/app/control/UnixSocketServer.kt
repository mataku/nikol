package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.platform.control.SocketLibc
import io.github.mataku.nikol.platform.control.SocketPlatform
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread

internal const val MAX_CONTROL_CONNECTIONS = 32

// FFM rather than the JDK's Unix-domain channels, which on macOS give neither the descriptor nor the peer's process id.
/**
 * [admits] decides from the peer's process id, before anything is read, who the peer is, or null when it may not talk.
 * [handle] gets who the peer is, one request line, and a check of whether the peer has hung up, and returns one response line.
 * Both run on a thread of their own per connection.
 */
// The peer is resolved once, in admits, and handed to handle: resolving it again after the read would let a peer that holds the read open exit and have its process id reused by another process.
class UnixSocketServer<P : Any> internal constructor(
  private val path: Path,
  private val admits: (peerPid: Int) -> P?,
  private val readTimeoutSeconds: Int,
  // Runs once a connection is counted as reading, for a test to wait on: admits returns before the count.
  private val beforeRead: () -> Unit,
  private val handle: (peer: P, line: String, peerGone: () -> Boolean) -> String,
) {
  constructor(
    path: Path,
    admits: (peerPid: Int) -> P?,
    readTimeoutSeconds: Int = READ_TIMEOUT_SECONDS,
    handle: (peer: P, line: String, peerGone: () -> Boolean) -> String,
  ) : this(path, admits, readTimeoutSeconds, {}, handle)

  private val platform = SocketPlatform.current

  @Volatile
  private var fd = -1

  @Volatile
  private var closed = false

  private val connections = Semaphore(MAX_CONTROL_CONNECTIONS)

  // Counted per peer while its request is read, so that one peer sending slowly on many connections cannot take them all before it is known what it asks.
  private val reading = ConcurrentHashMap<P, Int>()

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
    // Before listen, so that nobody can connect while the socket still has the mode bind gave it.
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
        // No event says a descriptor was freed, and poll reports the socket readable at once, so the retry waits a fixed time.
        @Suppress("SleepCall") Thread.sleep(ACCEPT_RETRY_MILLIS)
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
      // A send waits at most as long as a read: a peer that stops reading its response would otherwise hold the connection for good.
      platform.prepare(arena, client, readTimeoutSeconds, readTimeoutSeconds)
      val pid = platform.peerProcessId(arena, client) ?: return
      val peer = admits(pid) ?: return
      if (reading.merge(peer, 1, Int::plus)!! > MAX_READING_PER_PEER) {
        reading.computeIfPresent(peer) { _, count -> (count - 1).takeIf { it > 0 } }
        return
      }
      val line = try {
        beforeRead()
        readLine(arena, client)
      } finally {
        reading.computeIfPresent(peer) { _, count -> (count - 1).takeIf { it > 0 } }
      } ?: return
      val response = try {
        handle(peer, line) { peerGone(client) }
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
    // The socket's timeout bounds each read, not the request: a peer sending a byte now and then would otherwise hold the connection for good.
    val deadline = System.nanoTime() + readTimeoutSeconds * 1_000_000_000L
    while (line.size() <= MAX_REQUEST_BYTES && System.nanoTime() < deadline) {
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
    const val MAX_READING_PER_PEER = 4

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
