package io.github.mataku.nikol.platform.file

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UntrustedFilesTest {
  private val folder: Path = createTempDirectory("nikol-untrusted")

  @AfterTest
  fun clean() {
    folder.deleteRecursively()
  }

  @Test
  fun aRegularFileWithinTheLimitIsReadWhole() {
    val file = folder.resolve("a.txt").also { it.writeText("hello") }
    val read = readUntrusted(file, 5)!!
    assertEquals("hello", read.text)
    assertFalse(read.cut)
  }

  @Test
  fun aFileLargerThanOneStepOfTheBufferIsReadWhole() {
    val text = (0 until 100_000).joinToString("") { (it % 10).toString() }
    val file = folder.resolve("a.txt").also { it.writeText(text) }
    val read = readUntrusted(file, 1024 * 1024)!!
    assertEquals(text, read.text)
    assertFalse(read.cut)
  }

  @Test
  fun aFileOfExactlyTheLimitIsNotCut() {
    val text = "x".repeat(32 * 1024)
    val file = folder.resolve("a.txt").also { it.writeText(text) }
    val read = readUntrusted(file, text.length)!!
    assertEquals(text, read.text)
    assertFalse(read.cut)
  }

  @Test
  fun aFileOverALimitPastSeveralStepsIsCutThere() {
    val file = folder.resolve("a.txt").also { it.writeText("y".repeat(70_000)) }
    val read = readUntrusted(file, 50_000)!!
    assertEquals("y".repeat(50_000), read.text)
    assertTrue(read.cut)
  }

  @Test
  fun aLongerFileIsCutAtTheLimitAndSaysSo() {
    val file = folder.resolve("a.txt").also { it.writeText("hello world") }
    val read = readUntrusted(file, 5)!!
    assertEquals("hello", read.text)
    assertTrue(read.cut)
  }

  @Test
  fun theFirstLineIsReadWithoutTheRest() {
    val file = folder.resolve("a.jsonl").also { it.writeText("first\n" + "x".repeat(100_000)) }
    assertEquals("first", readUntrustedLine(file, 1024))
  }

  @Test
  fun aFirstLineLongerThanTheLimitIsCut() {
    val file = folder.resolve("a.jsonl").also { it.writeText("x".repeat(40_000) + "\nrest") }
    assertEquals("x".repeat(20_000), readUntrustedLine(file, 20_000))
  }

  @Test
  fun aLinkIsNotReadForItsFirstLine() {
    val target = folder.resolve("a.txt").also { it.writeText("secret\n") }
    assertNull(readUntrustedLine(Files.createSymbolicLink(folder.resolve("link"), target), 64))
  }

  @Test
  fun aLinkIsNotFollowed() {
    val target = folder.resolve("a.txt").also { it.writeText("secret") }
    assertNull(readUntrusted(Files.createSymbolicLink(folder.resolve("link"), target), 64))
  }

  @Test
  fun aFolderAMissingFileAndAFifoAreNotRead() {
    assertNull(readUntrusted(folder, 64))
    assertNull(readUntrusted(folder.resolve("missing"), 64))
    val fifo = folder.resolve("fifo")
    assertEquals(0, ProcessBuilder("mkfifo", fifo.toString()).start().waitFor())
    assertNull(readUntrusted(fifo, 64))
  }

  @Test
  fun aFifoIsRefusedWithoutWaitingForAWriter() {
    val fifo = folder.resolve("fifo")
    assertEquals(0, ProcessBuilder("mkfifo", fifo.toString()).start().waitFor())
    val read = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it).apply { isDaemon = true } }.submit<BoundedRead?> { readUntrusted(fifo, 64) }
    assertNull(read.get(5, java.util.concurrent.TimeUnit.SECONDS))
  }

  // A hard link is a regular file to every check of links, and a worker can make one to a file it may not read.
  @Test
  fun aFileWithASecondNameIsRefusedWhenAskedFor() {
    val target = folder.resolve("secret").also { it.writeText("key") }
    val second = Files.createLink(folder.resolve("report"), target)
    assertEquals("key", readUntrusted(second, 64)?.text)
    assertNull(readUntrusted(second, 64, singleLink = true))
    Files.delete(target)
    assertEquals("key", readUntrusted(second, 64, singleLink = true)?.text)
  }
}
