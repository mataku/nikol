package io.github.mataku.nikol.files

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/** The first bytes of a file, up to the limit it was read with; [cut] when the file held more. */
class BoundedRead(val bytes: ByteArray, val cut: Boolean) {
  val text: String get() = bytes.decodeToString()
}

/**
 * Reads a file that someone else may write, such as a worker's report or a repository's HEAD: only a regular file, never through a link, and never more than [maxBytes].
 * Null when it is not a regular file or cannot be read.
 */
// Opened without following a link and read into a fixed buffer, not checked first and then read by path: the writer could swap the file for a link to /dev/zero between the check and the read.
// A FIFO swapped in after the check still blocks the open; that stops only the calling thread.
fun readUntrusted(path: Path, maxBytes: Int): BoundedRead? = try {
  if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
    null
  } else {
    Files.newByteChannel(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS).use { channel ->
      val buffer = ByteBuffer.allocate(maxBytes + 1)
      while (buffer.hasRemaining()) {
        if (channel.read(buffer) < 0) break
      }
      val cut = buffer.position() > maxBytes
      BoundedRead(buffer.array().copyOf(minOf(buffer.position(), maxBytes)), cut)
    }
  }
} catch (_: IOException) {
  null
}
