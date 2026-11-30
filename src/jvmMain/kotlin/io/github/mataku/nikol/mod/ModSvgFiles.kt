package io.github.mataku.nikol.mod

import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import kotlin.io.path.isRegularFile

class ModSvgFiles(private val maxBytes: Long = MAX_SVG_BYTES) {
  private data class Stamp(val modified: Long, val size: Long)

  private class Read(val stamp: Stamp, val text: String)

  private val cache = HashMap<Path, Read>()

  @Synchronized
  fun read(folder: Path, name: String): String? {
    if (!isSvgIcon(name)) return null
    return try {
      val file = folder.resolve(name).toRealPath().takeIf { it.startsWith(folder.toRealPath()) && it.isRegularFile() } ?: return null
      val stamp = Stamp(Files.getLastModifiedTime(file).toMillis(), Files.size(file))
      if (stamp.size > maxBytes) return null
      cache[file]?.takeIf { it.stamp == stamp }?.text ?: readAtMost(file)?.also { cache[file] = Read(stamp, it) }
    } catch (e: IOException) {
      null
    } catch (e: InvalidPathException) {
      null
    }
  }

  // Bounded by the bytes read rather than only by the size checked before: the file can grow between the two.
  private fun readAtMost(file: Path): String? {
    val bytes = Files.newInputStream(file).use { it.readNBytes(maxBytes.toInt() + 1) }
    return if (bytes.size > maxBytes) null else bytes.decodeToString()
  }
}
