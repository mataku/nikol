package io.github.mataku.nikol.platform.control

import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.nio.file.Path

private const val SOL_SOCKET = 0xffff
private const val SO_NOSIGPIPE = 0x1022
private const val SO_SNDTIMEO = 0x1005
private const val SO_RCVTIMEO = 0x1006
private const val TIMEVAL_SIZE = 16
private const val SOL_LOCAL = 0
private const val LOCAL_PEERPID = 0x002

/** macOS: `sockaddr_un` starts with a length byte, and the peer's process id comes from `LOCAL_PEERPID`. */
internal object MacSocketPlatform : SocketPlatform {
  // A length byte, a family byte, then a 104-byte path.
  override val addressSize = 106
  override val pathCapacity = 103

  override fun writeAddress(address: MemorySegment, path: ByteArray) {
    require(path.size <= pathCapacity) { "socket path is too long" }
    address.set(JAVA_BYTE, 0, addressSize.toByte())
    address.set(JAVA_BYTE, 1, SocketLibc.AF_UNIX.toByte())
    MemorySegment.copy(path, 0, address, JAVA_BYTE, 2, path.size)
  }

  override val sendFlags = 0

  override fun prepare(arena: Arena, client: Int, readTimeoutSeconds: Int, sendTimeoutSeconds: Int) {
    val on = arena.allocate(JAVA_INT).also { it.set(JAVA_INT, 0, 1) }
    SocketLibc.setsockopt.invoke(client, SOL_SOCKET, SO_NOSIGPIPE, on, 4) as Int
    setTimeout(arena, client, SO_RCVTIMEO, readTimeoutSeconds)
    setTimeout(arena, client, SO_SNDTIMEO, sendTimeoutSeconds)
  }

  /** The read and send timeouts of [socket] in seconds, as [prepare] set them; for tests. */
  internal fun timeoutSeconds(arena: Arena, socket: Int): Pair<Long?, Long?> = timeout(arena, socket, SO_RCVTIMEO) to timeout(arena, socket, SO_SNDTIMEO)

  // struct timeval: a 64-bit tv_sec, then a 32-bit tv_usec padded to 16 bytes.
  private fun setTimeout(arena: Arena, socket: Int, option: Int, seconds: Int) {
    val timeout = arena.allocate(TIMEVAL_SIZE.toLong())
    timeout.set(JAVA_LONG, 0, seconds.toLong())
    SocketLibc.setsockopt.invoke(socket, SOL_SOCKET, option, timeout, TIMEVAL_SIZE) as Int
  }

  private fun timeout(arena: Arena, socket: Int, option: Int): Long? {
    val timeout = arena.allocate(TIMEVAL_SIZE.toLong())
    val length = arena.allocate(JAVA_INT).also { it.set(JAVA_INT, 0, TIMEVAL_SIZE) }
    if (SocketLibc.getsockopt.invoke(socket, SOL_SOCKET, option, timeout, length) as Int != 0) return null
    return timeout.get(JAVA_LONG, 0)
  }

  override fun peerProcessId(arena: Arena, client: Int): Int? {
    val pid = arena.allocate(JAVA_INT)
    val length = arena.allocate(JAVA_INT).also { it.set(JAVA_INT, 0, 4) }
    if (SocketLibc.getsockopt.invoke(client, SOL_LOCAL, LOCAL_PEERPID, pid, length) as Int != 0) return null
    return pid.get(JAVA_INT, 0)
  }

  override fun socketPath(home: Path): Path = home.resolve("Library/Application Support/nikol/nikol.sock")
}
