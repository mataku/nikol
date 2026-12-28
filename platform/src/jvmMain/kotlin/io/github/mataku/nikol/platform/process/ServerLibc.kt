package io.github.mataku.nikol.platform.process

import io.github.mataku.nikol.platform.control.SocketPlatform
import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG

object ServerLibc {
  private val libc = linker.defaultLookup()
  private val platform = ServerSocketPlatform.current

  private val socketpair = libc.function("socketpair", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS)
  private val recvmsg = libc.function("recvmsg", JAVA_LONG, JAVA_INT, ADDRESS, JAVA_INT)
  private val shutdown = libc.function("shutdown", JAVA_INT, JAVA_INT, JAVA_INT)
  private val fcntl = libc.function("fcntl", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, variadicFrom = 2)
  private val setsockopt = libc.function("setsockopt", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT)
  private val socket = libc.function("socket", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT)
  private val connect = libc.function("connect", JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT)
  private val getsockopt = libc.function("getsockopt", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS)

  private const val AF_UNIX = 1
  private const val SOCK_STREAM = 1
  private const val F_SETFD = 2
  private const val FD_CLOEXEC = 1
  private const val SCM_RIGHTS = 1
  private const val SHUT_RDWR = 2
  private const val TIMEVAL_SIZE = 16

  // Not the 8 KB default: a send on the app's side runs on the caller's thread, the UI's for a resize, and would wait whenever the server is a little behind.
  const val SOCKET_BUFFER_BYTES = 1 shl 20

  private const val MSG_IOV = 16L
  private const val MSG_IOVLEN = 24L
  private const val MSG_CONTROL = 32L
  private const val MSG_CONTROLLEN = 40L
  private const val IOVEC_SIZE = 16L

  // Room for many descriptors at once: a read can take several Opened messages, and descriptors that do not fit are lost (MSG_CTRUNC).
  private const val MAX_FDS = 64
  private val controlSize = platform.controlHeader + 4 * MAX_FDS

  fun pair(): Pair<Int, Int> = Arena.ofConfined().use { arena ->
    val fds = arena.allocate(JAVA_INT, 2)
    check(socketpair.invoke(AF_UNIX, SOCK_STREAM, 0, fds) as Int == 0) { "socketpair failed" }
    val pair = fds.get(JAVA_INT, 0) to fds.get(JAVA_INT, 4)
    for (fd in listOf(pair.first, pair.second)) {
      prepare(fd)
      val size = arena.allocateFrom(JAVA_INT, SOCKET_BUFFER_BYTES)
      setsockopt.invoke(fd, platform.solSocket, platform.sendBuffer, size, 4) as Int
      setsockopt.invoke(fd, platform.solSocket, platform.receiveBuffer, size, 4) as Int
    }
    pair
  }

  fun connect(path: String): Int? = Arena.ofConfined().use { arena ->
    val addresses = SocketPlatform.current
    val bytes = path.toByteArray()
    if (bytes.size > addresses.pathCapacity) return null
    val fd = socket.invoke(AF_UNIX, SOCK_STREAM, 0) as Int
    if (fd < 0) return null
    val address = arena.allocate(addresses.addressSize.toLong())
    addresses.writeAddress(address, bytes)
    if (connect.invoke(fd, address, addresses.addressSize) as Int != 0) {
      Libc.close.invoke(fd) as Int
      return null
    }
    prepare(fd)
    val size = arena.allocateFrom(JAVA_INT, SOCKET_BUFFER_BYTES)
    setsockopt.invoke(fd, platform.solSocket, platform.sendBuffer, size, 4) as Int
    setsockopt.invoke(fd, platform.solSocket, platform.receiveBuffer, size, 4) as Int
    fd
  }

  fun receiveTimeout(fd: Int, millis: Long) = Arena.ofConfined().use { arena ->
    // struct timeval: a 64-bit tv_sec, then a 32-bit tv_usec padded to 16 bytes.
    val timeout = arena.allocate(TIMEVAL_SIZE.toLong())
    timeout.set(JAVA_LONG, 0, millis / 1000)
    timeout.set(JAVA_INT, 8, ((millis % 1000) * 1000).toInt())
    setsockopt.invoke(fd, platform.solSocket, platform.receiveTimeout, timeout, TIMEVAL_SIZE) as Int
  }

  fun sendBufferBytes(fd: Int): Int = Arena.ofConfined().use { arena ->
    val size = arena.allocate(JAVA_INT)
    val length = arena.allocateFrom(JAVA_INT, 4)
    check(getsockopt.invoke(fd, platform.solSocket, platform.sendBuffer, size, length) as Int == 0) { "getsockopt failed" }
    size.get(JAVA_INT, 0)
  }

  fun shutDown(fd: Int) {
    shutdown.invoke(fd, SHUT_RDWR) as Int
  }

  fun prepare(fd: Int) {
    fcntl.invoke(fd, F_SETFD, FD_CLOEXEC) as Int
    platform.setNoSigpipe?.let { fcntl.invoke(fd, it, 1) as Int }
  }

  class Received(val count: Long, val fds: List<Int>, val truncated: Boolean)

  // Everything recvmsg needs is allocated once here: the reader runs for the server's lifetime, and memory taken from its arena on each read is freed only when the server goes.
  class Receiver(private val fd: Int, val capacity: Int) : AutoCloseable {
    private val arena = Arena.ofConfined()
    val buffer: MemorySegment = arena.allocate(capacity.toLong())
    private val iov = arena.allocate(IOVEC_SIZE, 8)
    private val control = arena.allocate(controlSize.toLong(), platform.controlAlignment.toLong())
    private val message = arena.allocate(platform.messageSize, 8)

    init {
      iov.set(ADDRESS, 0, buffer)
      iov.set(JAVA_LONG, 8, capacity.toLong())
    }

    fun receive(): Received = receive(fd, iov, control, message)

    override fun close() = arena.close()
  }

  private fun receive(fd: Int, iov: MemorySegment, control: MemorySegment, message: MemorySegment): Received {
    message.fill(0)
    message.set(ADDRESS, MSG_IOV, iov)
    message.set(JAVA_INT, MSG_IOVLEN, 1)
    message.set(ADDRESS, MSG_CONTROL, control)
    message.set(JAVA_INT, MSG_CONTROLLEN, controlSize)
    val count = recvmsg.invoke(fd, message, 0) as Long
    if (count <= 0) return Received(count, emptyList(), false)
    val fds = ArrayList<Int>()
    val controlLength = message.get(JAVA_INT, MSG_CONTROLLEN)
    val header = platform.controlHeader
    val level = platform.controlLevel
    var at = 0
    while (at + header <= controlLength) {
      val size = control.get(JAVA_INT, at.toLong())
      if (size < header || at + size > controlLength) break
      if (control.get(JAVA_INT, at.toLong() + level) == platform.solSocket && control.get(JAVA_INT, at + level + 4L) == SCM_RIGHTS) {
        for (i in 0 until (size - header) / 4) fds += control.get(JAVA_INT, at + header + 4L * i)
      }
      at += (size + platform.controlAlignment - 1) and (platform.controlAlignment - 1).inv()
    }
    fds.forEach(::prepare)
    return Received(count, fds, message.get(JAVA_INT, platform.messageFlags) and platform.controlTruncated != 0)
  }
}
