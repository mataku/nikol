package io.github.mataku.nikol.files

import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path

// Bounded by the bytes read rather than by Files.size before the read: the file can grow between the two, and a link to a device such as /dev/zero reports no size at all.
fun readAtMost(file: Path, maxBytes: Long, strict: Boolean = false): String? {
  val bytes = Files.newInputStream(file).use { it.readNBytes(Math.toIntExact(maxBytes) + 1) }
  if (bytes.size > maxBytes) return null
  return if (strict) Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString() else bytes.decodeToString()
}
