package io.github.mataku.nikol.lint

import dev.detekt.api.Finding
import dev.detekt.test.TestConfig
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.createEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SleepCallTest {
  private val env = createEnvironment()
  private val rule = SleepCall(
    TestConfig(
      "forbidden" to listOf(
        mapOf("value" to "java.lang.Thread.sleep", "reason" to "Wait for the event."),
        mapOf("value" to "java.util.concurrent.TimeUnit.sleep", "reason" to "Wait for the event."),
      ),
    ),
  )

  private fun lint(code: String): List<Finding> = rule.lintWithContext(env, code)

  private fun lines(findings: List<Finding>) = findings.map { it.entity.location.source.line }

  @Test
  fun `reports a sleep however it is written`() {
    val findings = lint(
      """
      import java.util.concurrent.TimeUnit
      fun f() {
        Thread.sleep(5)
        java.lang.Thread.sleep(5, 0)
        TimeUnit.MILLISECONDS.sleep(5)
      }
      """.trimIndent(),
    )
    assertEquals(listOf(3, 4, 5), lines(findings))
    assertTrue("Wait for the event." in findings.first().message)
  }

  @Test
  fun `passes waiting with a deadline`() {
    val findings = lint(
      """
      import java.util.concurrent.CountDownLatch
      import java.util.concurrent.TimeUnit
      fun f(latch: CountDownLatch, thread: Thread) {
        latch.await(5, TimeUnit.SECONDS)
        thread.join(5000)
      }
      """.trimIndent(),
    )
    assertEquals(0, findings.size)
  }

  @Test
  fun `a suppression on the call covers that call only`() {
    val findings = lint(
      """
      fun f() {
        @Suppress("SleepCall") Thread.sleep(5)
        Thread.sleep(5)
      }
      """.trimIndent(),
    )
    assertEquals(listOf(3), lines(findings))
  }
}
