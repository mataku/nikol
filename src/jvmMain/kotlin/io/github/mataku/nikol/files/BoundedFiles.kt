package io.github.mataku.nikol.files

import io.github.mataku.nikol.process.ProcessPlatform
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path

// Bounded by the bytes read rather than by Files.size before the read: the file can grow between the two, and a link to a device such as /dev/zero reports no size at all.
// Opened without waiting and checked through the open descriptor, as readUntrusted is, but following links, since mods, settings and themes are often linked from a dotfiles folder: a path checked and then opened could be swapped for a FIFO in between, and opening it would stop the reading thread.
fun readAtMost(file: Path, maxBytes: Long, strict: Boolean = false): String? {
  val read = readOpened(file, Math.toIntExact(maxBytes), ProcessPlatform.current.linkedReadFlags)
    ?: throw if (Files.exists(file)) IOException("$file cannot be read as a regular file") else NoSuchFileException(file.toString())
  if (read.cut) return null
  return if (strict) Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(read.bytes)).toString() else read.bytes.decodeToString()
}
