package io.github.mataku.nikol.lens

import java.nio.file.Files
import java.nio.file.Path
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
    directory.toFile().deleteRecursively()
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
}
