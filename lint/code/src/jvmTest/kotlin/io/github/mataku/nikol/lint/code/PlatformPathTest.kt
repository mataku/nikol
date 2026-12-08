package io.github.mataku.nikol.lint.code

import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals

class PlatformPathTest {
  private val rule = PlatformPath(TestConfig())

  private fun lines(code: String) = rule.lint(code).map { it.entity.location.source.line }

  @Test
  fun `reports the macOS folders in a literal, whole or as segments`() {
    val code = """
      val a = "/Applications/nikol.app"
      val b = listOf("Library", "Application Support")
      val c = "Library/Logs"
      val d = "/System/Library/Sounds"
      fun e(home: String) = "${'$'}home/Library/Application Support/nikol"
    """.trimIndent()
    assertEquals(listOf(1, 2, 2, 3, 4, 5), lines(code))
  }

  @Test
  fun `leaves words that are not those folders alone`() {
    val code = """
      val a = "LibraryView"
      val b = "my library"
      val c = "Libraryx/y"
      val d = "Applications"
    """.trimIndent()
    assertEquals(emptyList(), lines(code))
  }

  @Test
  fun `leaves a suppressed literal alone`() {
    val code = """
      @Suppress("PlatformPath")
      val a = "/Applications"
      val b = "/Applications"
    """.trimIndent()
    assertEquals(listOf(3), lines(code))
  }
}
