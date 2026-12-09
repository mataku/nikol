package io.github.mataku.nikol.platform.file

import io.github.mataku.nikol.platform.process.Libc
import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path

/** The first bytes of a file, up to the limit it was read with; [cut] when the file held more. */
class BoundedRead(val bytes: ByteArray, val cut: Boolean) {
  val text: String get() = bytes.decodeToString()
}

/**
 * Reads a file that someone else may write, such as a worker's report or a repository's HEAD: only a regular file, never through a link, and never more than [maxBytes].
 * Null when it is not a regular file or cannot be read.
 * With [singleLink], also null when the file has another name: a writer that cannot read a file can still give it a second name in a folder it may write, as a hard link, which no check of links sees.
 */
// Opened without following a link and checked through the open descriptor, not checked by path and then opened: the writer could swap the file for a link to /dev/zero, or for a FIFO, between the check and the read.
// Opened without waiting, since opening a FIFO waits for a writer that may never come, and the thread waiting would hold what it holds for good, such as a connection of the control socket.
fun readUntrusted(path: Path, maxBytes: Int, singleLink: Boolean = false): BoundedRead? = readOpened(path, maxBytes, FilePlatform.current.untrustedReadFlags, singleLink)

internal fun readOpened(path: Path, maxBytes: Int, flags: Int, singleLink: Boolean = false): BoundedRead? = Arena.ofConfined().use { arena ->
  val fd = Libc.open.invoke(arena.allocateFrom(path.toString()), flags) as Int
  if (fd < 0) return null
  try {
    // The descriptor's own entry under /dev/fd tells what was opened, whatever the path names now.
    if (!Files.isRegularFile(Path.of("/dev/fd/$fd"))) return null
    if (singleLink && !hasOneName(fd)) return null
    // Made the size of the file rather than of the limit: the arena zeroes what it allocates, and most files read here are a small part of their limit.
    // One byte over the size, so that the read that finds the end needs no new buffer; grown only when the file grew after the size was taken.
    val limit = maxBytes + 1L
    val size = runCatching { Files.size(Path.of("/dev/fd/$fd")) }.getOrDefault(READ_STEP_BYTES)
    var buffer = arena.allocate(size.coerceIn(0, maxBytes.toLong()) + 1)
    var total = 0L
    while (total < limit) {
      if (total == buffer.byteSize()) buffer = arena.allocate(minOf(limit, buffer.byteSize() * 2)).copyFrom(buffer)
      val count = Libc.read.invoke(fd, buffer.asSlice(total), buffer.byteSize() - total) as Long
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

private fun hasOneName(fd: Int): Boolean = try {
  Files.getAttribute(Path.of("/dev/fd/$fd"), "unix:nlink") == 1
} catch (e: java.io.IOException) {
  false
} catch (e: UnsupportedOperationException) {
  false
}

/**
 * The first line of a file someone else may write, without its newline, read as [readUntrusted] reads, never more than [maxBytes].
 * Read in steps and stopped at the newline, so that a long file whose first line is short costs only that line.
 * Null when it is not a regular file or cannot be read.
 */
fun readUntrustedLine(path: Path, maxBytes: Int): String? = Arena.ofConfined().use { arena ->
  val fd = Libc.open.invoke(arena.allocateFrom(path.toString()), FilePlatform.current.untrustedReadFlags) as Int
  if (fd < 0) return null
  try {
    if (!Files.isRegularFile(Path.of("/dev/fd/$fd"))) return null
    val step = minOf(LINE_STEP_BYTES, maxBytes).coerceAtLeast(1)
    val buffer = arena.allocate(step.toLong())
    val line = ByteArrayOutputStream()
    while (line.size() < maxBytes) {
      val count = Libc.read.invoke(fd, buffer, minOf(step, maxBytes - line.size()).toLong()) as Long
      if (count < 0) return null
      if (count == 0L) break
      val bytes = buffer.asSlice(0, count).toArray(JAVA_BYTE)
      val end = bytes.indexOf('\n'.code.toByte())
      line.write(bytes, 0, if (end >= 0) end else bytes.size)
      if (end >= 0) break
    }
    line.toByteArray().decodeToString()
  } finally {
    Libc.close.invoke(fd) as Int
  }
}

private const val LINE_STEP_BYTES = 16 * 1024
private const val READ_STEP_BYTES = 16 * 1024L
