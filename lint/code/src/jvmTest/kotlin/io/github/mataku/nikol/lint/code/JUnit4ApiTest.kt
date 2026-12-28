package io.github.mataku.nikol.lint.code

import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JUnit4ApiTest {
  private val rule = JUnit4Api(
    TestConfig(
      "forbidden" to listOf(
        mapOf("value" to "org.junit.Test", "reason" to "Use kotlin.test.Test."),
        mapOf("value" to "org.junit.rules.**", "reason" to "Use @TempDir."),
      ),
    ),
  )

  private fun lint(code: String) = rule.lint(code, compile = false)

  @Test
  fun `reports a JUnit 4 test however it is named`() {
    val findings = lint("import org.junit.Test\nclass T { @Test fun f() {} }")
    assertEquals(1, findings.size)
    assertTrue("Use kotlin.test.Test." in findings.single().message)
    assertEquals(1, lint("import org.junit.*\nclass T { @Test fun f() {} }").size)
    assertEquals(1, lint("class T { @org.junit.Test fun f() {} }").size)
    assertEquals(1, lint("import org.junit.rules.TemporaryFolder").size)
  }

  @Test
  fun `takes kotlin test and JUnit Jupiter`() {
    val code = """
      import kotlin.test.Test
      import org.junit.jupiter.api.condition.EnabledOnOs
      import org.junit.jupiter.api.condition.OS
      class T {
        @Test @EnabledOnOs(OS.MAC) fun f() {}
        @org.junit.jupiter.api.Test fun g() {}
      }
    """.trimIndent()
    assertEquals(0, lint(code).size)
  }
}
