package io.github.mataku.nikol.platform.control

import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.nio.file.Path

/**
 * What the system answers differently on each OS for nikol's Unix socket: the layout of `struct sockaddr_un`, the socket option values,
 * how a peer's process id is read, how a write to a peer that has gone is kept from raising SIGPIPE, and where the socket lives.
 * The calls that are the same on every POSIX system stay in [SocketLibc].
 */
interface SocketPlatform {
  /** The size of `struct sockaddr_un`. */
  val addressSize: Int

  /** The longest path [writeAddress] takes, in bytes, without its terminating zero. */
  val pathCapacity: Int

  /** Fills [address], [addressSize] zeroed bytes, with [path]. */
  fun writeAddress(address: MemorySegment, path: ByteArray)

  /** The flags for `send` on a connected socket. */
  val sendFlags: Int

  /** Called once on each accepted socket before it is read or written; a read waits at most [readTimeoutSeconds], and a send at most [sendTimeoutSeconds]. */
  fun prepare(arena: Arena, client: Int, readTimeoutSeconds: Int, sendTimeoutSeconds: Int)

  /** The process id of the peer of [client], or null when the system does not tell. */
  fun peerProcessId(arena: Arena, client: Int): Int?

  fun socketPath(home: Path): Path

  companion object {
    val current: SocketPlatform by lazy {
      val os = System.getProperty("os.name").orEmpty()
      check(os.startsWith("Mac")) { "Nikol has no socket support for $os" }
      MacSocketPlatform
    }
  }
}
