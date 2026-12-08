package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.platform.file.nikolSupportFolder
import io.github.mataku.nikol.platform.file.readAtMost
import io.github.mataku.nikol.lens.core.isLensFilePath
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.createDirectories
import kotlin.io.path.isRegularFile

fun defaultLensDataPath(): Path = nikolSupportFolder().resolve("lens-data")

class LensData(private val root: Path, private val maxBytes: Long = 1024 * 1024) {
  fun read(id: String, path: String): String? {
    val file = inside(id, path, create = false)?.takeIf { it.isRegularFile() } ?: return null
    return try {
      readAtMost(file, maxBytes, strict = true)
    } catch (e: IOException) {
      null
    }
  }

  fun write(id: String, path: String, text: String): Boolean {
    if (text.encodeToByteArray().size > maxBytes) return false
    val file = inside(id, path, create = true) ?: return false
    return try {
      // Written beside the file and moved over it, so that a reader never sees half a file.
      val temporary = Files.createTempFile(file.parent, ".${file.fileName}", ".tmp")
      try {
        Files.writeString(temporary, text)
        Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
      } finally {
        Files.deleteIfExists(temporary)
      }
      true
    } catch (e: IOException) {
      false
    }
  }

  // Folders are resolved after links, since a link inside the lens's folder could lead anywhere, and checked before any is made, so that a refused path leaves nothing behind; the file itself must not be a link.
  private fun inside(id: String, path: String, create: Boolean): Path? {
    if (!isLensFilePath(id) || id.contains('/') || !isLensFilePath(path)) return null
    return try {
      val folder = root.resolve(id)
      val file = folder.resolve(path).normalize()
      if (create) folder.createDirectories()
      val base = folder.toRealPath()
      val existing = generateSequence(file.parent) { it.parent }.first { Files.exists(it) }
      if (!existing.toRealPath().startsWith(base)) return null
      if (create) file.parent.createDirectories()
      val parent = file.parent.toRealPath()
      if (!parent.startsWith(base) || Files.isSymbolicLink(file)) null else parent.resolve(file.fileName)
    } catch (e: IOException) {
      null
    } catch (e: InvalidPathException) {
      null
    }
  }
}
