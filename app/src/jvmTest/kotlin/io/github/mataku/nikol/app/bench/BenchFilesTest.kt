package io.github.mataku.nikol.app.bench

import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.io.path.readBytes
import kotlin.io.path.readLines
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

class BenchFilesTest {
  private val sizes = mapOf("ascii" to 4_096L, "japanese" to 4_096L, "sgr" to 4_096L)

  @Test
  fun eachFileHoldsAtLeastItsSizeInLinesOfItsKind() {
    val directory = Files.createTempDirectory("nikol-bench")
    writeBenchFiles(directory, sizes)
    for ((name, size) in sizes) assertTrue(Files.size(directory.resolve("$name.txt")) >= size, name)
    assertTrue(directory.resolve("ascii.txt").readLines().all { line -> line.isNotEmpty() && line.all { it.code < 128 } })
    assertTrue(directory.resolve("japanese.txt").readLines().all { line -> line.isNotEmpty() && line.all { it.code > 127 } })
    assertTrue(directory.resolve("sgr.txt").readLines().all { it.startsWith("\u001b[38;5;") && it.trimEnd().endsWith("\u001b[0m") })
    directory.deleteRecursively()
  }

  @Test
  fun theFilesAreTheSameEachTime() {
    val first = Files.createTempDirectory("nikol-bench")
    val second = Files.createTempDirectory("nikol-bench")
    writeBenchFiles(first, sizes)
    writeBenchFiles(second, sizes)
    for (name in sizes.keys) assertContentEquals(first.resolve("$name.txt").readBytes(), second.resolve("$name.txt").readBytes(), name)
    first.deleteRecursively()
    second.deleteRecursively()
  }
}
