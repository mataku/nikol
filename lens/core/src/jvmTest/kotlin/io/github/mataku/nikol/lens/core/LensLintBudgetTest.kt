package io.github.mataku.nikol.lens.core

import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

// On the JVM only, as MarkdownBudgetTest is: the Kotlin/Native test binary is too slow for its times to say anything.
class LensLintBudgetTest {
  private class OneLens(private val main: String) : LensLintFiles {
    private val texts = mapOf("/lenses/repo/manifest.json" to "{}", "/lenses/repo/main.js" to main)

    override fun folders(folder: String): List<String>? = if (folder == "/lenses") listOf("repo") else null

    override fun info(path: String, root: String): FileInfo =
      texts[path]?.let { FileInfo(FileState.REGULAR, it.length.toLong()) } ?: if (path == "/lenses/repo") FileInfo(FileState.NOT_A_FILE) else FileInfo(FileState.MISSING)

    override fun read(path: String, maxBytes: Long): String? = texts[path]?.takeIf { it.length <= maxBytes }
  }

  // This thread's CPU time, not the wall clock, so that a busy machine running the whole build's tests does not fail it.
  private inline fun <T> timed(block: () -> T): Pair<T, Duration> {
    val threads = ManagementFactory.getThreadMXBean()
    val started = threads.currentThreadCpuTime
    val result = block()
    return result to (threads.currentThreadCpuTime - started).nanoseconds
  }

  // Each pattern stops at a brace, so that a file of many braces is read once rather than from every brace to the next.
  @Test
  fun aFileOfManyBracesIsReadQuickly() {
    val (problems, took) = timed { lintLenses("/lenses", OneLens("import{".repeat(20_000) + "{".repeat(40_000))) }
    assertEquals(emptyList(), problems)
    assertTrue(took < 1.seconds, "took $took")
  }
}
