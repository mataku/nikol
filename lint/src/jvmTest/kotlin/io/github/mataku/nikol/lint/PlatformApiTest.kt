package io.github.mataku.nikol.lint

import dev.detekt.api.Finding
import dev.detekt.test.TestConfig
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.createEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlatformApiTest {
  private val env = createEnvironment()
  private val rule = PlatformApi(
    TestConfig(
      "forbidden" to listOf(
        mapOf("value" to "java.lang.ProcessBuilder", "reason" to "Run commands from the platform code."),
        mapOf("value" to "java.awt.Desktop", "reason" to "Use ui/mac."),
      ),
    ),
  )

  private fun lint(code: String): List<Finding> = rule.lintWithContext(env, code)

  private fun lines(findings: List<Finding>) = findings.map { it.entity.location.source.line }

  @Test
  fun `reports a forbidden class whether imported or written with its full name`() {
    val findings = lint(
      """
      import java.lang.ProcessBuilder
      fun f() {
        ProcessBuilder("ls").start()
        java.lang.ProcessBuilder("ls")
      }
      """.trimIndent(),
    )
    assertEquals(listOf(3, 3, 4), lines(findings))
    assertTrue("Run commands from the platform code." in findings.first().message)
  }

  @Test
  fun `reports the members and nested classes of a forbidden class`() {
    val findings = lint("fun f() = java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.OPEN)")
    assertTrue(findings.size >= 3)
  }

  @Test
  fun `reports reading the OS name and leaves other properties alone`() {
    val findings = lint(
      """
      fun f() {
        System.getProperty("os.name")
        System.getProperty("user.home")
        java.lang.System.getProperty("os.name", "")
      }
      """.trimIndent(),
    )
    assertEquals(listOf(2, 4), lines(findings))
    assertTrue("os.name" in findings.first().message)
  }

  @Test
  fun `leaves a suppressed use alone`() {
    val findings = lint(
      """
      @Suppress("PlatformApi")
      fun allowed() = System.getProperty("os.name")
      fun other() = System.getProperty("os.name")
      """.trimIndent(),
    )
    assertEquals(listOf(3), lines(findings))
  }
}
