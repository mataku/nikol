package io.github.mataku.nikol.lint

import dev.detekt.api.Finding
import dev.detekt.test.TestConfig
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.createEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ForbiddenApiTest {
  private val env = createEnvironment()
  private val rule = ForbiddenApi(
    TestConfig(
      "forbidden" to listOf(
        mapOf("value" to "androidx.compose.ui.window.Popup", "reason" to "Use MacPopup."),
        mapOf("value" to "androidx.compose.material.**", "reason" to "Use ui/mac."),
        mapOf("value" to "javax.swing.J*", "reason" to "Use Alert."),
        mapOf("value" to "java.awt.Desktop.browse", "reason" to "Use openLink."),
      ),
    ),
  )
  private val compose = """
    package androidx.compose.ui.window
    fun Popup(onDismissRequest: () -> Unit) {}
  """.trimIndent()
  private val material = """
    package androidx.compose.material.icons
    class Icon
  """.trimIndent()

  private fun lint(code: String): List<Finding> = rule.lintWithContext(env, code, compose, material)

  private fun lines(findings: List<Finding>) = findings.map { it.entity.location.source.line }

  @Test
  fun `reports an imported call`() {
    val findings = lint(
      """
      import androidx.compose.ui.window.Popup
      fun f() { Popup {} }
      """.trimIndent(),
    )
    assertEquals(listOf(2), lines(findings))
    assertTrue("Use MacPopup." in findings.single().message)
  }

  @Test
  fun `reports a call written with its full name`() {
    val findings = lint("fun f() { androidx.compose.ui.window.Popup {} }")
    assertEquals(1, findings.size)
  }

  @Test
  fun `reports a reference to the function`() {
    val findings = lint("val p = androidx.compose.ui.window::Popup")
    assertEquals(1, findings.size)
  }

  @Test
  fun `reports a class in a forbidden package at any depth`() {
    val findings = lint("val i = androidx.compose.material.icons.Icon()")
    assertEquals(1, findings.size)
  }

  @Test
  fun `reports a Swing class and its members but not other Swing utilities`() {
    val findings = lint(
      """
      fun f() {
        javax.swing.JOptionPane.showMessageDialog(null, "hi")
        javax.swing.SwingUtilities.invokeLater {}
      }
      """.trimIndent(),
    )
    assertEquals(listOf(2, 2), lines(findings))
  }

  @Test
  fun `reports a type written in a declaration`() {
    val findings = lint("fun f(d: javax.swing.JDialog) = Unit")
    assertEquals(1, findings.size)
  }

  @Test
  fun `reports only the forbidden member of a class`() {
    val findings = lint(
      """
      import java.awt.Desktop
      import java.net.URI
      fun f() {
        Desktop.getDesktop().browse(URI("https://example.com"))
        Desktop.getDesktop().open(java.io.File("/"))
      }
      """.trimIndent(),
    )
    assertEquals(listOf(4), lines(findings))
  }

  @Test
  fun `leaves a file without forbidden references alone`() {
    val findings = lint(
      """
      import javax.swing.JOptionPane
      fun f() = javax.swing.SwingUtilities.isEventDispatchThread()
      """.trimIndent(),
    )
    assertEquals(emptyList(), findings)
  }

  @Test
  fun `leaves a suppressed use alone and still reports the others`() {
    val findings = lint(
      """
      @Suppress("ForbiddenApi")
      fun allowed(frame: javax.swing.JFrame) = frame.rootPane
      fun other(frame: javax.swing.JFrame) = frame.rootPane
      """.trimIndent(),
    )
    assertEquals(listOf(3, 3), lines(findings))
  }

  @Test
  fun `reports an unresolved name that a pattern could stand for`() {
    val findings = lint(
      """
      fun f() {
        Popup {}
        JThing()
        unknown()
      }
      """.trimIndent(),
    )
    assertEquals(listOf(2, 3), lines(findings))
    assertTrue("could not be resolved" in findings.first().message)
  }

  @Test
  fun `a pattern star stays inside one name segment`() {
    val regex = patternRegex("javax.swing.J*")
    assertTrue(regex.matches("javax.swing.JOptionPane"))
    assertTrue(!regex.matches("javax.swing.SwingUtilities"))
    assertTrue(!regex.matches("javax.swing.Jx.Inner"))
    assertTrue(patternRegex("androidx.compose.material.**").matches("androidx.compose.material.icons.Icon"))
    assertTrue(!patternRegex("androidx.compose.material.**").matches("androidx.compose.material3.Button"))
    assertEquals(null, lastSegmentRegex("androidx.compose.material.**"))
    assertTrue(lastSegmentRegex("javax.swing.J*")!!.matches("JDialog"))
  }
}
