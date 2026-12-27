package io.github.mataku.nikol.lens.runtime

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.readLines
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LensLogTest {
  private val directory: Path = Files.createTempDirectory("nikol-lens-log")
  private val path = directory.resolve("Logs/nikol/lenses.log")

  @AfterTest
  fun clean() {
    directory.deleteRecursively()
  }

  @Test
  fun writesOneLinePerMessage() {
    val log = LensLog(path)
    log.write("Timeline: line one\nline two")
    log.write("Timeline: again")
    val lines = path.readLines()
    assertEquals(2, lines.size)
    assertTrue(lines[0].endsWith("Timeline: line one line two"), lines[0])
  }

  @Test
  fun movesAFullFileAside() {
    val log = LensLog(path, maxBytes = 10)
    log.write("Timeline: first message")
    log.write("Timeline: second")
    assertTrue(path.resolveSibling("lenses.log.1").exists())
    assertTrue(path.readLines().single().endsWith("Timeline: second"))
  }

  // Console lines and names come from lenses: an escape sequence would run in a terminal that shows the log, and a line break or carriage return would forge an entry.
  @Test
  fun controlAndInvisibleCharactersDoNotReachTheFile() {
    LensLog(path).write("Note: console: a\u001b[31mred\u0007\r\u0085x\u202e\tend")
    val line = path.readLines().single()
    assertTrue(line.endsWith("Note: console: a [31mred   x end"), line)
  }
}
