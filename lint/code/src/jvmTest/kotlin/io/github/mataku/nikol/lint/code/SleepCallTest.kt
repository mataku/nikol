package io.github.mataku.nikol.lint.code

import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SleepCallTest {
  private val rule = SleepCall(TestConfig())

  private fun lines(code: String) = rule.lint(code.trimIndent()).map { it.entity.location.source.line }

  @Test
  fun `reports a sleep however it is written`() {
    val code = """
      import java.util.concurrent.TimeUnit
      import java.util.concurrent.TimeUnit.SECONDS
      import java.util.concurrent.locks.LockSupport
      fun f() {
        Thread.sleep(5)
        java.lang.Thread.sleep(5, 0)
        TimeUnit.MILLISECONDS.sleep(5)
        SECONDS.sleep(1)
        LockSupport.parkNanos(5)
      }
    """
    assertEquals(listOf(5, 6, 7, 8, 9), lines(code))
    assertTrue("wait for the event" in rule.lint(code.trimIndent()).first().message)
  }

  @Test
  fun `reports a sleep passed as a reference and one imported by its own name`() {
    val code = """
      import java.lang.Thread.sleep
      val pause: (Long) -> Unit = Thread::sleep
      fun f() = sleep(5)
      val other: (Long) -> Unit = ::sleep
    """
    assertEquals(listOf(2, 3, 4), lines(code))
  }

  @Test
  fun `reports a sleep under the alias an import gives the function or its class, and after a wildcard import of the class`() {
    assertEquals(listOf(2), lines("import java.lang.Thread.sleep as nap\nfun f() = nap(5)"))
    assertEquals(listOf(2), lines("import java.lang.Thread as T\nfun f() = T.sleep(5)"))
    assertEquals(listOf(2), lines("import java.lang.Thread.*\nfun f() = sleep(5)"))
    assertEquals(listOf(2), lines("typealias T = Thread\nfun f() = T.sleep(5)"))
    assertEquals(listOf(1), lines("fun f() = `Thread`.sleep(5)"))
  }

  @Test
  fun `reports every sleep in a file that imports TimeUnit, whatever it is called on`() {
    val code = """
      import java.util.concurrent.TimeUnit
      fun f(unit: TimeUnit) {
        unit.sleep(1)
        with(TimeUnit.SECONDS) { sleep(1) }
        TimeUnit.valueOf("SECONDS").sleep(1)
      }
    """
    assertEquals(listOf(3, 4, 5), lines(code))
    assertEquals(listOf(2), lines("val unit = java.util.concurrent.TimeUnit.SECONDS\nfun f() = unit.sleep(1)"))
    assertEquals(listOf(3), lines("import java.util.concurrent.*\nval unit = TimeUnit.SECONDS\nfun f() = unit.sleep(1)"))
    assertEquals(listOf(2), lines("import java.util.concurrent.TimeUnit.SECONDS as S\nfun f() = S.sleep(1)"))
    // The price of telling the sleep without its type: a function of the code's own named sleep is reported too in such a file.
    assertEquals(listOf(2), lines("import java.util.concurrent.TimeUnit\nfun f(platform: Platform) = platform.sleep(5)"))
  }

  @Test
  fun `reports the sleeps of Kotlin Native`() {
    assertEquals(listOf(2), lines("import platform.posix.usleep\nfun f() = usleep(5u)"))
    assertEquals(listOf(2), lines("import platform.posix.*\nfun f() = nanosleep(a, b)"))
    assertEquals(listOf(1, 2), lines("fun f() = platform.posix.usleep(5u)\nfun g() = platform.posix.sleep(1u)"))
  }

  @Test
  fun `passes waiting with a deadline`() {
    val code = """
      import java.util.concurrent.CountDownLatch
      import java.util.concurrent.TimeUnit
      fun f(latch: CountDownLatch, thread: Thread) {
        latch.await(5, TimeUnit.SECONDS)
        thread.join(5000)
      }
    """
    assertEquals(emptyList(), lines(code))
  }

  @Test
  fun `passes a function of the code's own that is named sleep`() {
    val code = """
      interface Platform { fun sleep(millis: Long) }
      fun sleep(millis: Long) = Unit
      fun f(platform: Platform) {
        platform.sleep(5)
        sleep(5)
      }
    """
    assertEquals(emptyList(), lines(code))
  }

  @Test
  fun `a suppression on the call covers that call only`() {
    val code = """
      fun f() {
        @Suppress("SleepCall") Thread.sleep(5)
        Thread.sleep(5)
      }
    """
    assertEquals(listOf(3), lines(code))
  }
}
