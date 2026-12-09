package io.github.mataku.nikol.lint.code

import dev.detekt.api.Finding
import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpacingLiteralTest {
  private val rule = SpacingLiteral(TestConfig("calls" to listOf("padding", "spacedBy", "RoundedCornerShape")))

  private fun lint(code: String): List<Finding> = rule.lint(code)

  private fun lines(findings: List<Finding>) = findings.map { it.entity.location.source.line }

  @Test
  fun `reports a number of dp in spacing and corners`() {
    val findings = lint(
      """
      fun f() {
        Modifier.padding(6.dp)
        Modifier.padding(horizontal = Spacing.s, vertical = 3.dp)
        Arrangement.spacedBy(2.dp)
        RoundedCornerShape(3.5.dp)
      }
      """.trimIndent(),
    )
    assertEquals(listOf(2, 3, 4, 5), lines(findings))
    assertTrue("take it from Spacing" in findings.first().message)
    assertTrue("take it from Corners" in findings.last().message)
  }

  @Test
  fun `reports a number inside arithmetic`() {
    assertEquals(1, lint("fun f() = Modifier.padding(Spacing.s + 2.dp)").size)
  }

  @Test
  fun `passes Spacing, Corners, zero and other calls`() {
    val findings = lint(
      """
      fun f() {
        Modifier.padding(Spacing.s).padding(0.dp)
        RoundedCornerShape(Corners.control)
        Arrangement.spacedBy(Spacing.grid(3))
        Modifier.size(14.dp).border(1.dp)
      }
      """.trimIndent(),
    )
    assertEquals(0, findings.size)
  }
}
