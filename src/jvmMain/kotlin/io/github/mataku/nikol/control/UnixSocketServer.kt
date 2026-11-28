package io.github.mataku.nikol.control

import io.github.mataku.nikol.ffi.function
import io.github.mataku.nikol.ffi.linker
import java.io.IOException
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.foreign.ValueLayout.JAVA_SHORT
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread

// FFM rather than the JDK's Unix-domain channels, which on macOS give neither the descriptor nor the peer's process id.
/** [handle] gets the process id of the peer and one request line, and returns one response line. It runs on a thread of its own per connection. */
class UnixSocketServer(private val path: Path, private val handle: (peerPid: Int, line: String) -> String) {
  @Volatile
  private var fd = -1

  @Volatile
  private var closed = false

  private val connections = Semaphore(MAX_CONNECTIONS)

  /** False when another process already answers on [path]. */
  fun start(): Boolean {
    if (answers(path)) return false
    Files.createDirectories(path.parent)
    Files.deleteIfExists(path)
    val bytes = path.toString().toByteArray()
    require(bytes.size < SUN_PATH_CAPACITY) { "socket path is too long: $path" }
    val socket = Native.socket.invoke(AF_UNIX, SOCK_STREAM, 0) as Int
    if (socket < 0) throw IOException("socket failed")
    Arena.ofConfined().use { arena ->
      val address = arena.allocate(SOCKADDR_UN_SIZE.toLong())
      address.set(JAVA_BYTE, 0, SOCKADDR_UN_SIZE.toByte())
      address.set(JAVA_BYTE, 1, AF_UNIX.toByte())
      MemorySegment.copy(bytes, 0, address, JAVA_BYTE, 2, bytes.size)
      if (Native.bind.invoke(socket, address, SOCKADDR_UN_SIZE) as Int != 0) {
        Native.close.invoke(socket) as Int
        throw IOException("bind failed for $path")
      }
    }
    Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"))
    if (Native.listen.invoke(socket, BACKLOG) as Int != 0) {
      Native.close.invoke(socket) as Int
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
    Native.close.invoke(socket) as Int
    Files.deleteIfExists(path)
  }

  // Waits in poll with a timeout: closing the descriptor from another thread does not wake a blocked accept on macOS.
  private fun acceptLoop(socket: Int) = Arena.ofConfined().use { arena ->
    val poll = arena.allocate(POLLFD_SIZE.toLong())
    while (!closed) {
      poll.set(JAVA_INT, 0, socket)
      poll.set(JAVA_SHORT, 4, POLLIN)
      poll.set(JAVA_SHORT, 6, 0)
      val ready = Native.poll.invoke(poll, 1, POLL_MILLIS) as Int
      if (closed) break
      if (ready <= 0) continue
      val client = Native.accept.invoke(socket, MemorySegment.NULL, MemorySegment.NULL) as Int
      if (client < 0) continue
      if (!connections.tryAcquire()) {
        Native.close.invoke(client) as Int
        continue
      }
      thread(name = "nikol-control-connection", isDaemon = true) {
        try {
          serve(client)
        } finally {
          Native.close.invoke(client) as Int
          connections.release()
        }
      }
    }
  }

  private fun serve(client: Int) = Arena.ofConfined().use { arena ->
    val on = arena.allocate(JAVA_INT).also { it.set(JAVA_INT, 0, 1) }
    Native.setsockopt.invoke(client, SOL_SOCKET, SO_NOSIGPIPE, on, 4) as Int
    val pid = arena.allocate(JAVA_INT)
    val length = arena.allocate(JAVA_INT).also { it.set(JAVA_INT, 0, 4) }
    if (Native.getsockopt.invoke(client, SOL_LOCAL, LOCAL_PEERPID, pid, length) as Int != 0) return
    val line = readLine(arena, client) ?: return
    val response = try {
      handle(pid.get(JAVA_INT, 0), line)
    } catch (e: RuntimeException) {
      return
    }
    writeAll(arena, client, (response + "\n").toByteArray())
  }

  private fun readLine(arena: Arena, client: Int): String? {
    val buffer = arena.allocate(CHUNK.toLong())
    val line = java.io.ByteArrayOutputStream()
    while (line.size() <= MAX_REQUEST_BYTES) {
      val count = (Native.read.invoke(client, buffer, CHUNK.toLong()) as Long).toInt()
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
      val written = Native.write.invoke(client, buffer.asSlice(offset), bytes.size - offset) as Long
      if (written <= 0) return
      offset += written
    }
  }

  private object Native {
    private val libc = linker.defaultLookup()

    @JvmField val socket = libc.function("socket", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT)
    @JvmField val bind = libc.function("bind", JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT)
    @JvmField val listen = libc.function("listen", JAVA_INT, JAVA_INT, JAVA_INT)
    @JvmField val accept = libc.function("accept", JAVA_INT, JAVA_INT, ADDRESS, ADDRESS)
    @JvmField val poll = libc.function("poll", JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT)
    @JvmField val getsockopt = libc.function("getsockopt", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS)
    @JvmField val setsockopt = libc.function("setsockopt", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT)
    @JvmField val read = libc.function("read", JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG)
    @JvmField val write = libc.function("write", JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG)
    @JvmField val close = libc.function("close", JAVA_INT, JAVA_INT)
  }

  private companion object {
    const val AF_UNIX = 1
    const val SOCK_STREAM = 1
    const val SOL_SOCKET = 0xffff
    const val SO_NOSIGPIPE = 0x1022
    const val SOL_LOCAL = 0
    const val LOCAL_PEERPID = 0x002
    const val POLLIN: Short = 0x0001
    const val POLLFD_SIZE = 8
    const val POLL_MILLIS = 500
    const val BACKLOG = 16
    const val MAX_CONNECTIONS = 32
    const val CHUNK = 65536
    const val MAX_REQUEST_BYTES = 16 * 1024 * 1024

    // macOS's sockaddr_un: a length byte, a family byte, then a 104-byte path.
    const val SOCKADDR_UN_SIZE = 106
    const val SUN_PATH_CAPACITY = 104

    // A socket file left by a nikol that crashed refuses connections, and only then is it replaced.
    fun answers(path: Path): Boolean = try {
      SocketChannel.open(StandardProtocolFamily.UNIX).use { it.connect(UnixDomainSocketAddress.of(path)) }
      true
    } catch (_: IOException) {
      false
    }
  }
}
