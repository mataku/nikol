package io.github.mataku.nikol.lint.code

import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClickTwiceConfirmationTest {
  private val rule = ClickTwiceConfirmation(TestConfig())

  private fun lines(code: String) = rule.lint(code).map { it.entity.location.source.line }

  @Test
  fun `reports a label that asks for a second click`() {
    val code = """
      val a = "Click again to delete"
      fun b(name: String) = "Press again to remove ${'$'}name"
      val c = "click Delete again to confirm"
      val d = "Tap again"
    """.trimIndent()
    assertEquals(listOf(1, 2, 3, 4), lines(code))
  }

  @Test
  fun `names Alert in its message`() {
    assertTrue("Alert" in rule.lint("""val a = "Click again to delete"""").single().message)
  }

  @Test
  fun `leaves other uses of again alone`() {
    val code = """
      val a = "nikol: no answer yet; run the same command again to keep waiting"
      val b = "Try again"
      val c = "Clicked"
    """.trimIndent()
    assertEquals(emptyList(), lines(code))
  }
}
