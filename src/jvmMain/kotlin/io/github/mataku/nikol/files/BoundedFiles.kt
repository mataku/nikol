package io.github.mataku.nikol.files

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path

/**
 * The text of [file] as UTF-8, or null when it holds more than [maxBytes].
 * Throws [IOException] when it cannot be read or is not UTF-8.
 */
// Bounded by the bytes read rather than by Files.size before the read: the file can grow between the two, and a link to a device such as /dev/zero reports no size at all.
fun readAtMost(file: Path, maxBytes: Long): String? {
  val bytes = Files.newInputStream(file).use { it.readNBytes(Math.toIntExact(maxBytes) + 1) }
  if (bytes.size > maxBytes) return null
  return Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
}
