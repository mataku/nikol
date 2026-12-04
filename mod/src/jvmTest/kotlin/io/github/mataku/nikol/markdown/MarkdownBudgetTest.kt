package io.github.mataku.nikol.markdown

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

// On the JVM only: the app parses there, and the Kotlin/Native test binary is too slow for its times to say anything.
class MarkdownBudgetTest {
  @Test
  fun slowParagraphsStopAtTheBudgetAndKeepTheirText() {
    val slow = "![".repeat(2_000)
    val started = TimeSource.Monotonic.markNow()
    val blocks = markdownBlocks(List(128) { slow }.joinToString("\n\n"), budget = 200.milliseconds)
    assertTrue(started.elapsedNow() < 3.seconds, "took ${started.elapsedNow()}")
    assertEquals(128, blocks.size)
    assertEquals(listOf(MarkdownSpan(slow)), (blocks.last() as MarkdownBlock.Paragraph).spans)
  }

  @Test
  fun thousandsOfNestedListItemsParseQuickly() {
    val text = (0 until 3_000).joinToString("\n") { "  ".repeat(it) + "- $it" }
    val started = TimeSource.Monotonic.markNow()
    assertTrue(markdownBlocks(text).single() is MarkdownBlock.ListBlock)
    assertTrue(started.elapsedNow() < 2.seconds, "took ${started.elapsedNow()}")
  }

  @Test
  fun aParseStopsOnceItIsCancelled() {
    val text = List(64) { "![".repeat(2_000) }.joinToString("\n\n")
    val started = TimeSource.Monotonic.markNow()
    assertEquals(listOf(MarkdownBlock.Code(null, text)), markdownBlocks(text, cancelled = { true }))
    assertTrue(started.elapsedNow() < 200.milliseconds, "took ${started.elapsedNow()}")
  }

  @Test
  fun listMarkersOnOneLineFinishInTime() {
    for (text in listOf("- ".repeat(10_000) + "x", "1. ".repeat(7_000) + "x", "> - ".repeat(5_000) + "x")) {
      val started = TimeSource.Monotonic.markNow()
      markdownBlocks(text)
      assertTrue(started.elapsedNow() < 2.seconds, "${text.take(8)} took ${started.elapsedNow()}")
    }
  }

  @Test
  fun aDocumentOfLinesAtTheBoundFinishesInTime() {
    val line = "- ".repeat(32) + "x"
    val started = TimeSource.Monotonic.markNow()
    markdownBlocks(List(512 * 1024 / (line.length + 1)) { line }.joinToString("\n"))
    assertTrue(started.elapsedNow() < 3.seconds, "took ${started.elapsedNow()}")
  }
}
