package io.github.mataku.nikol.lint

import dev.detekt.api.Finding
import dev.detekt.test.TestConfig
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.createEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ContinuousAnimationTest {
  private val env = createEnvironment()
  private val rule = ContinuousAnimation(
    TestConfig(
      "forbidden" to listOf(
        mapOf("value" to "anim.rememberInfiniteTransition", "reason" to "Step it on a timer."),
        mapOf("value" to "anim.infiniteRepeatable", "reason" to "Step it on a timer."),
      ),
    ),
  )
  private val animation = """
    package anim
    class InfiniteTransition
    fun rememberInfiniteTransition(): InfiniteTransition = InfiniteTransition()
    fun <T> infiniteRepeatable(value: T): T = value
    fun <T> tween(value: T): T = value
  """.trimIndent()

  private fun lint(code: String): List<Finding> = rule.lintWithContext(env, "import anim.*\n$code", animation)

  @Test
  fun `reports an animation that never ends`() {
    val findings = lint("fun f() { rememberInfiniteTransition(); infiniteRepeatable(1) }")
    assertEquals(2, findings.size)
    assertTrue("Step it on a timer." in findings.first().message)
  }

  @Test
  fun `passes an animation that ends`() {
    assertEquals(0, lint("fun f() = tween(1)").size)
  }
}
