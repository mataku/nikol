package io.github.mataku.nikol.lint.code

import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UiWaitTimeoutTest {
  private val rule = UiWaitTimeout(TestConfig())

  private fun lines(code: String) = rule.lint(code.trimIndent()).map { it.entity.location.source.line }

  @Test
  fun `reports a wait that takes the default timeout`() {
    val code = """
      import androidx.compose.ui.test.runComposeUiTest
      fun f() = runComposeUiTest {
        waitUntil { done }
        waitUntil("the list") { done }
        waitUntil(condition = { done })
        waitUntilAtLeastOneExists(hasText("a"))
        waitUntilNodeCount(hasText("a"), 2)
        rule.waitUntil { done }
      }
    """
    assertEquals(listOf(3, 4, 5, 6, 7, 8), lines(code))
    assertTrue("timeoutMillis = 10_000" in rule.lint(code.trimIndent()).first().message)
  }

  @Test
  fun `takes a wait with a timeout`() {
    val code = """
      import androidx.compose.ui.test.runComposeUiTest
      fun f() = runComposeUiTest {
        waitUntil(timeoutMillis = 5_000) { done }
        waitUntil(5_000) { done }
        waitUntil("the list", 5_000) { done }
        waitUntil(timeoutMillis = 10_000, condition = condition)
        waitUntilAtLeastOneExists(hasText("a"), 5_000)
        waitUntilNodeCount(hasText("a"), 2, timeoutMillis = 5_000)
      }
    """
    assertEquals(emptyList(), lines(code))
  }

  @Test
  fun `leaves out a function of the file's own and a file without UI tests`() {
    assertEquals(emptyList(), lines("import androidx.compose.ui.test.hasText\nfun waitUntil(done: () -> Boolean) = Unit\nfun f() = waitUntil { true }"))
    assertEquals(emptyList(), lines("fun f() = waitUntil { true }"))
  }
}
