package io.github.mataku.nikol.lint.code

import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FormButtonLabelTest {
  private val rule = FormButtonLabel(TestConfig("labels" to listOf("Save", "Cancel", "Delete", "OK")))

  private fun lines(code: String) = rule.lint(code).map { it.entity.location.source.line }

  @Test
  fun `reports a push button that answers a form`() {
    val code = """
      fun f() {
        MacPushButton("Save", {})
        MacPushButton(text = "Cancel", onClick = {})
        MacPushButton("Delete…", {})
        MacPushButton("Delete...", {})
        io.github.mataku.nikol.ui.core.mac.MacPushButton("OK", {})
      }
    """.trimIndent()
    assertEquals(listOf(2, 3, 4, 5, 6), lines(code))
  }

  @Test
  fun `names FormButtons in its message`() {
    val finding = rule.lint("""fun f() { MacPushButton("Save", {}) }""").single()
    assertTrue("FormButtons" in finding.message)
  }

  @Test
  fun `leaves other labels, other functions and labels not written out alone`() {
    val code = """
      fun f(label: String) {
        MacPushButton("Edit…", {})
        MacPushButton("Show in Finder", {})
        MacPushButton("Saved", {})
        MacPushButton(label, {})
        FormButton("Save", {})
      }
    """.trimIndent()
    assertEquals(emptyList(), lines(code))
  }
}
