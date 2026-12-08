package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.platform.file.readAtMost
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

/** Reads for lenses, limited to files under [home] after `..` and symbolic links are resolved. */
class LensFiles(home: Path, private val maxBytes: Long = 1024 * 1024) {
  val home: Path = home.toRealPath()

  fun resolve(path: String): Path? = try {
    val expanded = if (path == "~" || path.startsWith("~/")) home.resolve(path.removePrefix("~").removePrefix("/")) else Path.of(path)
    expanded.toRealPath().takeIf { it.startsWith(home) }
  } catch (e: IOException) {
    null
  } catch (e: java.nio.file.InvalidPathException) {
    null
  }

  fun read(path: String): String? {
    val file = resolve(path)?.takeIf { it.isRegularFile() } ?: return null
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
