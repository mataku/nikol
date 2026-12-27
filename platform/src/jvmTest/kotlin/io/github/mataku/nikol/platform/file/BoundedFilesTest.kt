package io.github.mataku.nikol.platform.file

import java.io.IOException
import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class BoundedFilesTest {
  private val folder = Files.createTempDirectory("nikol-bounded")

  @AfterTest
  fun cleanUp() {
    folder.deleteRecursively()
  }

  @Test
  fun aFileUpToTheLimitIsReadWhole() {
    val file = folder.resolve("a.txt").apply { writeText("abcd") }
    assertEquals("abcd", readAtMost(file, 4))
  }

  @Test
  fun aFileOverTheLimitIsNotRead() {
    val file = folder.resolve("a.txt").apply { writeText("abcde") }
    assertNull(readAtMost(file, 4))
  }

  @Test
  fun aLinkToADeviceIsRefused() {
    val link = Files.createSymbolicLink(folder.resolve("zero"), java.nio.file.Path.of("/dev/zero"))
    assertFailsWith<IOException> { readAtMost(link, 1024) }
  }

  @Test
  fun aLinkToAFileIsFollowed() {
    val file = folder.resolve("a.txt").apply { writeText("abc") }
    assertEquals("abc", readAtMost(Files.createSymbolicLink(folder.resolve("link"), file), 16))
  }

  @Test
  fun aFifoIsRefusedWithoutWaitingForAWriter() {
    val fifo = folder.resolve("fifo")
    assertEquals(0, ProcessBuilder("mkfifo", fifo.toString()).start().waitFor())
    assertFailsWith<IOException> { readAtMost(fifo, 16) }
  }

  @Test
  fun bytesThatAreNotUtf8AreReplacedOrThrowWhenStrict() {
    val file = folder.resolve("a.bin").apply { writeBytes(byteArrayOf(0xC3.toByte(), 0x28)) }
    assertEquals("\uFFFD(", readAtMost(file, 16))
    assertFailsWith<IOException> { readAtMost(file, 16, strict = true) }
  }
}
