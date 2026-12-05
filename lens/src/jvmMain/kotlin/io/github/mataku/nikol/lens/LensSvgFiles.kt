package io.github.mataku.nikol.lens

import io.github.mataku.nikol.files.readAtMost
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import kotlin.io.path.isRegularFile

class LensSvgFiles(private val maxBytes: Long = MAX_SVG_BYTES) {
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
      cache[file]?.takeIf { it.stamp == stamp }?.text ?: readAtMost(file, maxBytes)?.also { cache[file] = Read(stamp, it) }
    } catch (e: IOException) {
      null
    } catch (e: InvalidPathException) {
      null
    }
  }

}
