package io.github.mataku.nikol.settings

import io.github.mataku.nikol.state.ThemeFiles
import io.github.mataku.nikol.terminal.BUILTIN_THEMES
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.readText

private const val MAX_THEME_BYTES = 256 * 1024L

class ThemeFolder(val folder: Path) : ThemeFiles {
  // A name from settings.json is never taken as a path, so that "../settings.json" or an absolute path cannot be read as a theme.
  override fun read(name: String): String? {
    if (!isFileName(name)) return null
    val file = folder.resolve(name)
    return try {
      if (!file.isRegularFile() || Files.size(file) > MAX_THEME_BYTES) null else file.readText()
    } catch (_: IOException) {
      null
    }
  }

  fun names(): List<String> = try {
    Files.list(folder).use { files ->
      files.filter { it.isRegularFile() }.map { it.name }.filter { isFileName(it) && it !in BUILTIN_THEMES }.sorted().toList()
    }
  } catch (_: IOException) {
    emptyList()
  }

  private fun isFileName(name: String): Boolean = name.isNotBlank() && !name.startsWith(".") && '/' !in name && '\u0000' !in name
}
