package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.platform.file.readAtMost
import io.github.mataku.nikol.platform.file.readUntrusted
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/**
 * Reads for lenses, limited to files under [home] after `..` and symbolic links are resolved.
 * [unlinked] is a folder whose files other programs write with fewer rights than the lens reads with, the runs folder of `nikol agent`:
 * there a lens reads only the files right in a run's folder, and nothing through a link, or a worker could point its report at any file under [home] for a lens to show.
 */
class LensFiles(home: Path, private val maxBytes: Long = 1024 * 1024, private val unlinked: Path? = null) {
  val home: Path = home.toRealPath()

  // Known by the file it is as well as by its path: the system finds it under any spelling of its name's case, and a path compared as text would miss those.
  private class Guard(val folder: Path, val key: Any)

  // Found on the first read after it is made, with the first run.
  @Volatile private var guard: Guard? = null

  private fun guard(): Guard? = guard ?: unlinked?.let {
    try {
      val real = it.toRealPath().takeIf { folder -> folder.startsWith(home) } ?: return null
      Files.readAttributes(real, BasicFileAttributes::class.java).fileKey()?.let { key -> Guard(real, key) }
    } catch (e: IOException) {
      null
    }
  }?.also { guard = it }

  private fun expanded(path: String): Path = if (path == "~" || path.startsWith("~/")) home.resolve(path.removePrefix("~").removePrefix("/")) else Path.of(path)

  /** Where a path ends: [depth] names below the guarded folder, 0 for the folder itself, or -1 when it never went into it. */
  private class Place(val path: Path, val depth: Int)

  /**
   * Where [path] ends, or null when it cannot be followed, goes through a link inside the guarded folder, or leaves that folder again.
   * Walked name by name rather than resolved at once, since a resolved path no longer shows where a link was, and what is checked must be what is read:
   * checked and then resolved again, a worker could swap its report for a link in between. One lstat per name, and a resolve only at a link.
   * A link outside the folder that leads through one inside it is followed: only the user can make one.
   */
  private fun place(guard: Guard, path: String): Place? = try {
    val given = expanded(path).toAbsolutePath()
    walk(guard, given.root, given)
  } catch (e: IOException) {
    null
  } catch (e: java.nio.file.InvalidPathException) {
    null
  }

  private fun walk(guard: Guard, root: Path, given: Path): Place? {
    var at = root
    var depth = -1
    var entered = false
    for (name in given) {
      when (name.toString()) {
        "", "." -> Unit
        // The folder above where the path has led, as the system reads it, not the name before it in the text.
        ".." -> {
          at = at.parent ?: at
          if (depth >= 0) depth--
        }
        else -> {
          val next = at.resolve(name)
          val attributes = Files.readAttributes(next, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
          if (attributes.isSymbolicLink) {
            if (depth >= 0) return null
            at = next.toRealPath()
            depth = when {
              at == guard.folder -> 0
              at.startsWith(guard.folder) -> guard.folder.relativize(at).nameCount
              else -> -1
            }
          } else {
            at = next
            depth = if (depth >= 0) depth + 1 else if (attributes.fileKey() == guard.key) 0 else -1
          }
        }
      }
      entered = entered || depth >= 0
    }
    return Place(at, depth).takeUnless { entered && depth < 0 }
  }

  private fun resolveLinked(path: String): Path? = try {
    expanded(path).toRealPath().takeIf { it.startsWith(home) }
  } catch (e: IOException) {
    null
  } catch (e: java.nio.file.InvalidPathException) {
    null
  }

  fun resolve(path: String): Path? {
    val guard = guard() ?: return resolveLinked(path)
    val place = place(guard, path) ?: return null
    return if (place.depth < 0) resolveLinked(path) else place.path
  }

  fun read(path: String): String? {
    val guard = guard() ?: return readLinked(resolveLinked(path))
    val place = place(guard, path) ?: return null
    if (place.depth < 0) return readLinked(resolveLinked(path))
    // Only a file right in a run's folder, which the worker cannot replace: deeper, it could swap a folder on the way for a link after the walk.
    if (place.depth != 2) return null
    return readUntrusted(place.path, Math.toIntExact(maxBytes), singleLink = true)?.takeUnless { it.cut }?.text
  }

  private fun readLinked(resolved: Path?): String? {
    val file = resolved?.takeIf { it.isRegularFile() } ?: return null
    return try {
      readAtMost(file, maxBytes, strict = true)
    } catch (e: IOException) {
      null
    }
  }

  fun list(path: String): String? {
    val folder = resolve(path)?.takeIf { it.isDirectory() } ?: return null
    return try {
      Files.list(folder).use { entries ->
        JsonArray(entries.limit(MAX_ENTRIES).toList().mapNotNull(::entryJson)).toString()
      }
    } catch (e: IOException) {
      null
    } catch (e: UncheckedIOException) {
      null
    }
  }

  /** Changes whenever an entry of the folder is added, removed or written. */
  fun signature(folder: Path): Long = try {
    Files.list(folder).use { entries ->
      entries.limit(MAX_ENTRIES).toList().sumOf { 31L * it.name.hashCode() + (modifiedMillis(it) ?: 0) }
    }
  } catch (e: IOException) {
    0
  } catch (e: UncheckedIOException) {
    0
  }

  // A link is not followed for its time, so that a broken link or one leading outside the home folder neither fails the folder nor tells anything about its target.
  private fun modifiedMillis(entry: Path): Long? = try {
    Files.getLastModifiedTime(entry, LinkOption.NOFOLLOW_LINKS).toMillis()
  } catch (e: IOException) {
    null
  }

  // Only a link is resolved, since resolving walks every element of the path again and would make a listing several times slower.
  private fun entryJson(entry: Path): JsonObject? {
    val attributes = try {
      Files.readAttributes(entry, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
    } catch (e: IOException) {
      return null
    }
    val folder = if (attributes.isSymbolicLink) resolve(entry.toString())?.isDirectory() == true else attributes.isDirectory
    val modified = attributes.lastModifiedTime().toMillis()
    return JsonObject(mapOf("name" to JsonPrimitive(entry.name), "modified" to JsonPrimitive(modified), "folder" to JsonPrimitive(folder)))
  }

  private companion object {
    const val MAX_ENTRIES = 1_000L
  }
}
