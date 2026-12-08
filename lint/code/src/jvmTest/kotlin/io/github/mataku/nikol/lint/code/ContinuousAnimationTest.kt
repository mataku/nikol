package io.github.mataku.nikol.lint.code

import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ContinuousAnimationTest {
  private val rule = ContinuousAnimation(
    TestConfig(
      "forbidden" to listOf(
        mapOf("value" to "anim.rememberInfiniteTransition", "reason" to "Step it on a timer."),
        mapOf("value" to "anim.infiniteRepeatable", "reason" to "Step it on a timer."),
      ),
    ),
  )

  private fun lint(code: String) = rule.lint("import anim.infiniteRepeatable\nimport anim.rememberInfiniteTransition\nimport anim.tween\n$code")

  @Test
  fun `reports an animation that never ends`() {
    val findings = lint("fun f() { rememberInfiniteTransition(); infiniteRepeatable(1) }")
    assertEquals(2, findings.size)
    assertTrue("Step it on a timer." in findings.first().message)
  }

  @Test
  fun `passes an animation that ends`() {
    assertEquals(0, rule.lint("import anim.tween\nfun f() = tween(1)").size)
  }
}
