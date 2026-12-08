package io.github.mataku.nikol.platform.process

import java.lang.foreign.Arena
import kotlin.test.Test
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
}
