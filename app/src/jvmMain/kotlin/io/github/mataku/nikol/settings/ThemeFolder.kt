package io.github.mataku.nikol.settings

import io.github.mataku.nikol.files.readAtMost
import io.github.mataku.nikol.state.ThemeFiles
import io.github.mataku.nikol.terminal.BUILTIN_THEMES
import io.github.mataku.nikol.terminal.MAX_THEME_BYTES
import io.github.mataku.nikol.terminal.isThemeFileName
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

class ThemeFolder(val folder: Path) : ThemeFiles {
  override fun read(name: String): String? {
    if (!isThemeFileName(name)) return null
    val file = folder.resolve(name)
    return try {
      if (!file.isRegularFile()) null else readAtMost(file, MAX_THEME_BYTES.toLong())
    } catch (_: IOException) {
      null
    }
  }

  fun names(): List<String> = try {
    Files.list(folder).use { files ->
      files.filter { it.isRegularFile() }.map { it.name }.filter { isThemeFileName(it) && it !in BUILTIN_THEMES }.sorted().toList()
    }
  } catch (_: IOException) {
    emptyList()
  }
}
