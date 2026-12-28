package io.github.mataku.nikol.platform.process

import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerLibcTest {
  @Test
  fun aReadWithAReceiveTimeoutGivesUpWhenNothingComes() {
    val (one, other) = ServerLibc.pair()
    try {
      ServerLibc.receiveTimeout(one, 200)
      val started = System.nanoTime()
      val count = Arena.ofConfined().use { arena -> Libc.read.invoke(one, arena.allocate(16), 16L) as Long }
      val millis = (System.nanoTime() - started) / 1_000_000
      assertTrue(count < 0, "read gave $count")
      assertTrue(millis in 150..2_000, "read waited $millis ms")
    } finally {
      Libc.close.invoke(one) as Int
      Libc.close.invoke(other) as Int
    }
  }

  @Test
  fun descriptorsSentWithAMessageArrive() {
    val (one, other) = ServerLibc.pair()
    val sent = ServerLibc.pair()
    try {
      Arena.ofConfined().use { arena -> sendDescriptors(arena, one, listOf(sent.first, sent.second)) }
      val received = ServerLibc.Receiver(other, 16).use { it.receive() }
      try {
        assertEquals(1L, received.count)
        assertEquals(2, received.fds.size)
        assertFalse(received.truncated)
        // What is written into the copy of one end comes out of the other end.
        val text = Arena.ofConfined().use { arena ->
          Libc.write.invoke(received.fds[0], arena.allocateFrom("hi"), 2L) as Long
          arena.allocate(16).also { Libc.read.invoke(sent.second, it, 16L) as Long }.getString(0)
        }
        assertEquals("hi", text)
      } finally {
        received.fds.forEach { Libc.close.invoke(it) as Int }
      }
    } finally {
      listOf(one, other, sent.first, sent.second).forEach { Libc.close.invoke(it) as Int }
    }
  }

  private fun sendDescriptors(arena: Arena, socket: Int, fds: List<Int>) {
    val platform = ServerSocketPlatform.current
    val length = platform.controlHeader + 4 * fds.size
    val control = arena.allocate(length.toLong(), 8)
    control.set(JAVA_INT, 0, length)
    control.set(JAVA_INT, platform.controlLevel.toLong(), platform.solSocket)
    control.set(JAVA_INT, platform.controlLevel + 4L, SCM_RIGHTS)
    fds.forEachIndexed { index, fd -> control.set(JAVA_INT, platform.controlHeader + 4L * index, fd) }
    val iov = arena.allocate(16, 8)
    iov.set(ADDRESS, 0, arena.allocate(1))
    iov.set(JAVA_LONG, 8, 1)
    val message = arena.allocate(platform.messageSize, 8)
    message.set(ADDRESS, 16, iov)
    message.set(JAVA_INT, 24, 1)
    message.set(ADDRESS, 32, control)
    message.set(JAVA_INT, 40, length)
    val sendmsg = linker.defaultLookup().function("sendmsg", JAVA_LONG, JAVA_INT, ADDRESS, JAVA_INT)
    assertEquals(1L, sendmsg.invoke(socket, message, 0) as Long)
  }

  private companion object {
    const val SCM_RIGHTS = 1
  }
}
