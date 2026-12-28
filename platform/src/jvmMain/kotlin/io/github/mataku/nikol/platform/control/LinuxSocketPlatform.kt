package io.github.mataku.nikol.platform.control

import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_SHORT
import java.nio.file.Path

private const val SOL_SOCKET = 1
private const val SO_PEERCRED = 17
private const val SO_RCVTIMEO = 20
private const val SO_SNDTIMEO = 21
private const val MSG_NOSIGNAL = 0x4000
private const val UCRED_SIZE = 12

/** Linux: `sockaddr_un` starts with a two-byte family, the peer's process id comes from `SO_PEERCRED`, and each send says that it wants no SIGPIPE. */
internal object LinuxSocketPlatform : SocketPlatform {
  // A two-byte family, then a 108-byte path.
  override val addressSize = 110
  override val pathCapacity = 107

  override fun writeAddress(address: MemorySegment, path: ByteArray) {
    require(path.size <= pathCapacity) { "socket path is too long" }
    address.set(JAVA_SHORT, 0, SocketLibc.AF_UNIX.toShort())
    MemorySegment.copy(path, 0, address, JAVA_BYTE, 2, path.size)
  }

  override val sendFlags = MSG_NOSIGNAL

  override fun prepare(arena: Arena, client: Int, readTimeoutSeconds: Int, sendTimeoutSeconds: Int) {
    setTimeout(arena, client, SOL_SOCKET, SO_RCVTIMEO, readTimeoutSeconds)
    setTimeout(arena, client, SOL_SOCKET, SO_SNDTIMEO, sendTimeoutSeconds)
  }

  /** As [MacSocketPlatform.timeoutSeconds]. */
  internal fun timeoutSeconds(arena: Arena, socket: Int): Pair<Long?, Long?> =
    timeout(arena, socket, SOL_SOCKET, SO_RCVTIMEO) to timeout(arena, socket, SOL_SOCKET, SO_SNDTIMEO)

  override fun peerProcessId(arena: Arena, client: Int): Int? {
    // struct ucred: the process id, then the user's and the group's.
    val credentials = arena.allocate(UCRED_SIZE.toLong(), 4)
    val length = arena.allocateFrom(JAVA_INT, UCRED_SIZE)
    if (SocketLibc.getsockopt.invoke(client, SOL_SOCKET, SO_PEERCRED, credentials, length) as Int != 0) return null
    // 0 stands for a process this one cannot see, such as one outside its container.
    return credentials.get(JAVA_INT, 0).takeIf { it > 0 }
  }

  // Beside the rest of what Nikol keeps (nikolSupportFolder), which has one place on every system: Nikol itself does not run on Linux.
  override fun socketPath(home: Path): Path = MacSocketPlatform.socketPath(home)
}
