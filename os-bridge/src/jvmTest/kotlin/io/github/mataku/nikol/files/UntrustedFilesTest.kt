package io.github.mataku.nikol.files

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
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
    folder.toFile().deleteRecursively()
  }

  @Test
  fun aRegularFileWithinTheLimitIsReadWhole() {
    val file = folder.resolve("a.txt").also { it.writeText("hello") }
    val read = readUntrusted(file, 5)!!
    assertEquals("hello", read.text)
    assertFalse(read.cut)
  }

  @Test
  fun aLongerFileIsCutAtTheLimitAndSaysSo() {
    val file = folder.resolve("a.txt").also { it.writeText("hello world") }
    val read = readUntrusted(file, 5)!!
    assertEquals("hello", read.text)
    assertTrue(read.cut)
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
}
