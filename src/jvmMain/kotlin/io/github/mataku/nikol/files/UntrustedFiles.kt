package io.github.mataku.nikol.files

import io.github.mataku.nikol.process.Libc
import io.github.mataku.nikol.process.ProcessPlatform
import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.nio.file.Files
import java.nio.file.Path

/** The first bytes of a file, up to the limit it was read with; [cut] when the file held more. */
class BoundedRead(val bytes: ByteArray, val cut: Boolean) {
  val text: String get() = bytes.decodeToString()
}

/**
 * Reads a file that someone else may write, such as a worker's report or a repository's HEAD: only a regular file, never through a link, and never more than [maxBytes].
 * Null when it is not a regular file or cannot be read.
 */
// Opened without following a link and checked through the open descriptor, not checked by path and then opened: the writer could swap the file for a link to /dev/zero, or for a FIFO, between the check and the read.
// Opened without waiting, since opening a FIFO waits for a writer that may never come, and the thread waiting would hold what it holds for good, such as a connection of the control socket.
fun readUntrusted(path: Path, maxBytes: Int): BoundedRead? = readOpened(path, maxBytes, ProcessPlatform.current.untrustedReadFlags)

internal fun readOpened(path: Path, maxBytes: Int, flags: Int): BoundedRead? = Arena.ofConfined().use { arena ->
  val fd = Libc.open.invoke(arena.allocateFrom(path.toString()), flags) as Int
  if (fd < 0) return null
  try {
    // The descriptor's own entry under /dev/fd tells what was opened, whatever the path names now.
    if (!Files.isRegularFile(Path.of("/dev/fd/$fd"))) return null
    val buffer = arena.allocate(maxBytes + 1L)
    var total = 0L
    while (total <= maxBytes) {
      val count = Libc.read.invoke(fd, buffer.asSlice(total), maxBytes + 1L - total) as Long
      if (count < 0) return null
      if (count == 0L) break
      total += count
    }
    val kept = minOf(total, maxBytes.toLong()).toInt()
    BoundedRead(buffer.asSlice(0, kept.toLong()).toArray(JAVA_BYTE), total > maxBytes)
  } finally {
    Libc.close.invoke(fd) as Int
  }
}
