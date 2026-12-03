package io.github.mataku.nikol.mod

import io.github.mataku.nikol.files.readAtMost
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.isRegularFile

fun defaultModDataPath(): Path = Path(System.getProperty("user.home"), "Library", "Application Support", "nikol", "mod-data")

class ModData(private val root: Path, private val maxBytes: Long = 1024 * 1024) {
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

  // Folders are resolved after links, since a link inside the mod's folder could lead anywhere, and checked before any is made, so that a refused path leaves nothing behind; the file itself must not be a link.
  private fun inside(id: String, path: String, create: Boolean): Path? {
    if (!isModFilePath(id) || id.contains('/') || !isModFilePath(path)) return null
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
