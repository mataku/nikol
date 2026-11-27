package io.github.mataku.nikol.mod

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/** Reads for mods, limited to files under [home] after `..` and symbolic links are resolved. */
class ModFiles(home: Path, private val maxBytes: Long = 1024 * 1024) {
  private val home: Path = home.toRealPath()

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
      if (Files.size(file) > maxBytes) null else Files.readString(file)
    } catch (e: IOException) {
      null
    }
  }

  fun list(path: String): String? {
    val folder = resolve(path)?.takeIf { it.isDirectory() } ?: return null
    return try {
      Files.list(folder).use { entries ->
        JsonArray(
          entries.limit(MAX_ENTRIES).map { entry ->
            JsonObject(mapOf("name" to JsonPrimitive(entry.name), "modified" to JsonPrimitive(Files.getLastModifiedTime(entry).toMillis())))
          }.toList(),
        ).toString()
      }
    } catch (e: IOException) {
      null
    }
  }

  /** Changes whenever an entry of the folder is added, removed or written. */
  fun signature(folder: Path): Long = try {
    Files.list(folder).use { entries ->
      entries.limit(MAX_ENTRIES).mapToLong { 31L * it.name.hashCode() + Files.getLastModifiedTime(it).toMillis() }.sum()
    }
  } catch (e: IOException) {
    0
  }

  private companion object {
    const val MAX_ENTRIES = 1_000L
  }
}
