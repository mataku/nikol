package io.github.mataku.nikol.lens.runtime.markdown

import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

// On the JVM only: the app parses there, and the Kotlin/Native test binary is too slow for its times to say anything.
class MarkdownBudgetTest {
  // This thread's CPU time, not the wall clock: while the whole build's tests run at once, the thread can wait for a core longer than the parse takes.
  private inline fun <T> timed(block: () -> T): Pair<T, Duration> {
    val threads = ManagementFactory.getThreadMXBean()
    val started = threads.currentThreadCpuTime
    val result = block()
    return result to (threads.currentThreadCpuTime - started).nanoseconds
  }

  @Test
  fun slowParagraphsStopAtTheBudgetAndKeepTheirText() {
    val slow = "![".repeat(2_000)
    // Wall-clock time, and long enough for the blocks to be read before it passes, also on a busy machine: passed there, the whole text becomes one code block.
    val (blocks, took) = timed { markdownBlocks(List(128) { slow }.joinToString("\n\n"), budget = 500.milliseconds) }
    assertTrue(took < 3.seconds, "took $took")
    assertEquals(128, blocks.size)
    assertEquals(listOf(MarkdownSpan(slow)), (blocks.last() as MarkdownBlock.Paragraph).spans)
  }

  @Test
  fun thousandsOfNestedListItemsParseQuickly() {
    val text = (0 until 3_000).joinToString("\n") { "  ".repeat(it) + "- $it" }
    // The budget is wall-clock time, so the default one could cut this parse short on a busy machine and show the text as code.
    val (blocks, took) = timed { markdownBlocks(text, budget = 60.seconds) }
    assertTrue(blocks.single() is MarkdownBlock.ListBlock)
    assertTrue(took < 2.seconds, "took $took")
  }

  @Test
  fun aParseStopsOnceItIsCancelled() {
    val text = List(64) { "![".repeat(2_000) }.joinToString("\n\n")
    val (blocks, took) = timed { markdownBlocks(text, cancelled = { true }) }
    assertEquals(listOf(MarkdownBlock.Code(null, text)), blocks)
    assertTrue(took < 200.milliseconds, "took $took")
  }

  @Test
  fun listMarkersOnOneLineFinishInTime() {
    for (text in listOf("- ".repeat(10_000) + "x", "1. ".repeat(7_000) + "x", "> - ".repeat(5_000) + "x")) {
      val (_, took) = timed { markdownBlocks(text) }
      assertTrue(took < 2.seconds, "${text.take(8)} took $took")
    }
  }

  @Test
  fun aDocumentOfLinesAtTheBoundFinishesInTime() {
    val line = "- ".repeat(32) + "x"
    val (_, took) = timed { markdownBlocks(List(512 * 1024 / (line.length + 1)) { line }.joinToString("\n")) }
    assertTrue(took < 3.seconds, "took $took")
  }
}
