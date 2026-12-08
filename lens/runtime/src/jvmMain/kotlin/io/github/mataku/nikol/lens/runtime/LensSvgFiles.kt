package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.platform.file.readAtMost
import io.github.mataku.nikol.lens.core.MAX_SVG_BYTES
import io.github.mataku.nikol.lens.core.isSvgIcon
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import kotlin.io.path.isRegularFile

class LensSvgFiles(private val maxBytes: Long = MAX_SVG_BYTES) {
  private data class Stamp(val modified: Long, val size: Long)

  private class Read(val folder: Path, val stamp: Stamp, val text: String)

  private val cache = HashMap<Path, Read>()

  @Synchronized
  fun read(folder: Path, name: String): String? {
    if (!isSvgIcon(name)) return null
    return try {
      val realFolder = folder.toRealPath()
      val file = folder.resolve(name).toRealPath().takeIf { it.startsWith(realFolder) && it.isRegularFile() } ?: return null
      val stamp = Stamp(Files.getLastModifiedTime(file).toMillis(), Files.size(file))
      if (stamp.size > maxBytes) return null
      cache[file]?.takeIf { it.stamp == stamp }?.text ?: readAtMost(file, maxBytes)?.also { cache[file] = Read(realFolder, stamp, it) }
    } catch (e: IOException) {
      null
    } catch (e: InvalidPathException) {
      null
    }
  }

  /** Forgets the icons read from folders other than [folders], given resolved as [read] resolves them, so that a lens removed or renamed does not keep its icons. */
  @Synchronized
  fun retainFolders(folders: Set<Path>) {
    cache.values.removeAll { it.folder !in folders }
  }
}
