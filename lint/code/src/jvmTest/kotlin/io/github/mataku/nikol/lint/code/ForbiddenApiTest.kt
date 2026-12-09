package io.github.mataku.nikol.lint.code

import dev.detekt.api.Finding
import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ForbiddenApiTest {
  private val rule = ForbiddenApi(
    TestConfig(
      "forbidden" to listOf(
        mapOf("value" to "androidx.compose.ui.window.Popup", "reason" to "Use MacPopup."),
        mapOf("value" to "androidx.compose.foundation.clickable", "reason" to "Use macClickable."),
        mapOf("value" to "androidx.compose.material.**", "reason" to "Use ui/mac."),
        mapOf("value" to "androidx.compose.material3.**", "reason" to "Use ui/mac."),
        mapOf("value" to "javax.swing.J*", "reason" to "Use Alert."),
        mapOf("value" to "java.awt.Desktop.browse", "reason" to "Use openLink."),
        mapOf("value" to "androidx.compose.ui.text.LinkAnnotation.Url", "reason" to "Use openLink."),
      ),
      "members" to listOf(mapOf("value" to "defaultLookup", "reason" to "Load system libraries in the platform code.")),
    ),
  )

  private fun lint(code: String): List<Finding> = rule.lint(code.trimIndent())

  private fun lines(code: String) = lint(code).map { it.entity.location.source.line }

  @Test
  fun `reports an imported call with the reason`() {
    val findings = lint(
      """
      import androidx.compose.ui.window.Popup
      fun f() { Popup {} }
      """,
    )
    assertEquals(listOf(2), findings.map { it.entity.location.source.line })
    assertTrue("`androidx.compose.ui.window.Popup` is forbidden by `androidx.compose.ui.window.Popup`: Use MacPopup." in findings.single().message)
  }

  @Test
  fun `reports an imported function called on a value, whatever the value is`() {
    val code = """
      import androidx.compose.foundation.clickable
      import androidx.compose.ui.Modifier
      fun f(m: Modifier) {
        Modifier.clickable {}
        m.clickable {}
        m.then(m).clickable {}
      }
    """
    assertEquals(listOf(4, 5, 6), lines(code))
  }

  @Test
  fun `reports a name under the alias its import gives it, and a reference to it`() {
    assertEquals(listOf(2), lines("import androidx.compose.ui.window.Popup as Floating\nfun f() { Floating {} }"))
    assertEquals(listOf(2), lines("import androidx.compose.ui.window.Popup\nval p = ::Popup"))
  }

  @Test
  fun `reports a call and a type written with the full name`() {
    assertEquals(listOf(1), lines("fun f() { androidx.compose.ui.window.Popup {} }"))
    assertEquals(listOf(1), lines("fun f(d: javax.swing.JDialog) = Unit"))
    assertEquals(listOf(1), lines("class Mine : javax.swing.JPanel()"))
  }

  @Test
  fun `reports a class in a forbidden package at any depth`() {
    assertEquals(listOf(1), lines("val i = androidx.compose.material.icons.Icon()"))
    assertEquals(listOf(2), lines("import androidx.compose.material.icons.Icon\nval i = Icon()"))
    assertEquals(emptyList(), lines("import androidx.compose.material3x.Button\nval b = Button()"))
  }

  @Test
  fun `reports a function of a forbidden package where it is called on a value, so that a suppression there answers for it`() {
    val code = """
      import androidx.compose.material3.pulltorefresh.pullToRefresh
      import androidx.compose.ui.Modifier
      fun f() = Modifier.pullToRefresh()
      @Suppress("ForbiddenApi")
      fun allowed() = Modifier.pullToRefresh()
    """
    assertEquals(listOf(3), lines(code))
    assertEquals(listOf(3), lines("import androidx.compose.material.icons.filled.Add\nimport other.Icons\nval icon = Icons.Filled.Add"))
  }

  @Test
  fun `reports a Swing class once, with its members, but not other Swing utilities`() {
    val code = """
      fun f() {
        javax.swing.JOptionPane.showMessageDialog(null, "hi")
        javax.swing.SwingUtilities.invokeLater {}
      }
    """
    assertEquals(listOf(2), lines(code))
  }

  @Test
  fun `reports only the forbidden member of a class`() {
    val code = """
      import java.awt.Desktop
      import java.net.URI
      fun f() {
        Desktop.getDesktop().browse(URI("https://example.com"))
        Desktop.getDesktop().open(java.io.File("/"))
      }
    """
    assertEquals(listOf(4), lines(code))
  }

  @Test
  fun `reports the member of a class written in full, or held in a value or a receiver, in a file that names the class`() {
    assertEquals(listOf(1), lines("fun f(u: java.net.URI) = java.awt.Desktop.getDesktop().browse(u)"))
    assertEquals(listOf(3), lines("import java.awt.Desktop\nval desktop = Desktop.getDesktop()\nfun f(u: java.net.URI) = desktop.browse(u)"))
    assertEquals(listOf(2), lines("import java.awt.Desktop\nfun f(u: java.net.URI) = with(Desktop.getDesktop()) { browse(u) }"))
    assertEquals(listOf(2), lines("import java.awt.Desktop\nval open = Desktop.getDesktop()::browse"))
    assertTrue("is taken for `java.awt.Desktop.browse`" in lint("import java.awt.Desktop\nval open = Desktop.getDesktop()::browse").single().message)
  }

  // `browse` is not under `members` in this test, so that what is checked is the file naming the class.
  @Test
  fun `leaves a function of the same name alone in a file that does not name the class`() {
    assertEquals(emptyList(), lines("fun f(files: Files) = files.browse()"))
    assertEquals(emptyList(), lines("import java.awt.Desktop\nval browse = 1\nfun f() = Desktop.isDesktopSupported() && browse > 0"))
  }

  @Test
  fun `reports a nested class after its imported class, an alias of it, or a line break`() {
    assertEquals(listOf(2), lines("import androidx.compose.ui.text.LinkAnnotation\nval a = LinkAnnotation.Url(\"u\")"))
    assertEquals(listOf(2), lines("import androidx.compose.ui.text.LinkAnnotation as Link\nval a = Link.Url(\"u\")"))
    assertEquals(listOf(3), lines("import androidx.compose.ui.text.LinkAnnotation\nval a = LinkAnnotation\n  .Url(\"u\")"))
    assertEquals(listOf(2), lines("typealias Link = androidx.compose.ui.text.LinkAnnotation\nval a = Link.Url(\"u\")"))
    assertEquals(emptyList(), lines("import androidx.compose.ui.text.LinkAnnotation\nval a = LinkAnnotation.Clickable(\"u\") {}"))
  }

  @Test
  fun `reports a member forbidden by its name whatever it is called on`() {
    val findings = lint("fun f(linker: Any) = linker.defaultLookup().find(\"system\")")
    assertEquals(1, findings.size)
    assertTrue("`defaultLookup` is forbidden by `defaultLookup`: Load system libraries in the platform code." in findings.single().message)
    assertEquals(emptyList(), lines("val defaultLookup = 1\nval other = defaultLookup + 1"))
  }

  @Test
  fun `reports an import that brings a forbidden name when no use of it is written`() {
    val findings = lint("import javax.swing.JOptionPane\nfun f() = javax.swing.SwingUtilities.isEventDispatchThread()")
    assertEquals(listOf(1), findings.map { it.entity.location.source.line })
    assertTrue("The import of `javax.swing.JOptionPane`" in findings.single().message)
    assertEquals(listOf(2), lines("import javax.swing.JOptionPane\nfun f() = JOptionPane.showMessageDialog(null, \"hi\")"))
  }

  @Test
  fun `reports a wildcard import of a forbidden package, and the forbidden names after a wildcard import of their package`() {
    assertEquals(listOf(1), lines("import androidx.compose.material.*\nval b = Button()\nval c = println()"))
    assertEquals(listOf(2), lines("import javax.swing.*\nval a = JFrame()\nval b = SwingUtilities.isEventDispatchThread()"))
    assertEquals(listOf(2), lines("import androidx.compose.foundation.*\nfun f(m: Modifier) = m.clickable {}"))
    assertEquals(listOf(2), lines("import androidx.compose.ui.text.*\nval a = LinkAnnotation.Url(\"u\")"))
  }

  @Test
  fun `leaves a name in a comment or a string alone, and reads the code inside a string's template`() {
    val code = """
      // javax.swing.JFrame
      /** androidx.compose.ui.window.Popup */
      val a = "javax.swing.JFrame"
      val b = "${'$'}{javax.swing.JFrame()}"
    """
    assertEquals(listOf(4), lines(code))
  }

  @Test
  fun `leaves a suppressed use alone, down to one statement, and still reports the others`() {
    val code = """
      @Suppress("ForbiddenApi")
      fun allowed() = javax.swing.JFrame()
      fun other() {
        @Suppress("ForbiddenApi") val allowed = javax.swing.JFrame()
        val reported = javax.swing.JPanel()
      }
    """
    assertEquals(listOf(5), lines(code))
  }

  @Test
  fun `a suppressed use answers for its import`() {
    val code = """
      import javax.swing.JFrame
      @Suppress("ForbiddenApi")
      fun allowed() = JFrame()
    """
    assertEquals(emptyList(), lines(code))
  }

  @Test
  fun `a pattern star stays inside one name segment`() {
    val regex = patternRegex("javax.swing.J*")
    assertTrue(regex.matches("javax.swing.JOptionPane"))
    assertTrue(!regex.matches("javax.swing.SwingUtilities"))
    assertTrue(!regex.matches("javax.swing.Jx.Inner"))
    assertTrue(patternRegex("androidx.compose.material.**").matches("androidx.compose.material.icons.Icon"))
    assertTrue(!patternRegex("androidx.compose.material.**").matches("androidx.compose.material3.Button"))
  }
}
