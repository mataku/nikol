package io.github.mataku.nikol.platform.control

import io.github.mataku.nikol.platform.process.Libc
import io.github.mataku.nikol.platform.process.ServerLibc
import java.lang.foreign.Arena
import kotlin.test.Test
import kotlin.test.assertEquals

class SocketPlatformTest {
  @Test
  fun aPreparedSocketTimesOutItsReadsAndItsSends() {
    val socket = SocketLibc.socket.invoke(SocketLibc.AF_UNIX, SocketLibc.SOCK_STREAM, 0) as Int
    try {
      Arena.ofConfined().use { arena ->
        val platform = SocketPlatform.current
        platform.prepare(arena, socket, readTimeoutSeconds = 10, sendTimeoutSeconds = 7)
        val timeouts = when (platform) {
          is MacSocketPlatform -> platform.timeoutSeconds(arena, socket)
          is LinuxSocketPlatform -> platform.timeoutSeconds(arena, socket)
          else -> error("no timeouts of $platform")
        }
        assertEquals(10L to 7L, timeouts)
      }
    } finally {
      SocketLibc.close.invoke(socket) as Int
    }
  }

  @Test
  fun thePeerIsTheProcessAtTheOtherEnd() {
    val (one, other) = ServerLibc.pair()
    try {
      Arena.ofConfined().use { arena -> assertEquals(ProcessHandle.current().pid().toInt(), SocketPlatform.current.peerProcessId(arena, one)) }
    } finally {
      Libc.close.invoke(one) as Int
      Libc.close.invoke(other) as Int
    }
  }

  @Test
  fun aSendToAPeerThatHasGoneFailsWithoutASignal() {
    val (one, other) = ServerLibc.pair()
    Libc.close.invoke(other) as Int
    try {
      Arena.ofConfined().use { arena -> assertEquals(-1L, SocketLibc.send.invoke(one, arena.allocate(1), 1L, SocketPlatform.current.sendFlags) as Long) }
    } finally {
      Libc.close.invoke(one) as Int
    }
  }
}
