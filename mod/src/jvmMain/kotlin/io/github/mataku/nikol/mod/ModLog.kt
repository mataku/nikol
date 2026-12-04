package io.github.mataku.nikol.mod

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.APPEND
import java.nio.file.StandardOpenOption.CREATE
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists

fun defaultModLogPath(): Path = Path(System.getProperty("user.home"), "Library", "Logs", "nikol", "mods.log")

/**
 * Mod errors, one line each, since an app opened from the Dock or Finder has no visible stderr and a mod that fails before it draws
 * shows nothing in the window. At [maxBytes] the file moves to `mods.log.1`, so it never grows without end.
 */
class ModLog(private val path: Path, private val maxBytes: Long = 1024 * 1024) {
  @Synchronized
  fun write(message: String) {
    System.err.println("nikol: mod $message")
    try {
      path.parent.createDirectories()
      if (path.exists() && Files.size(path) > maxBytes) Files.move(path, path.resolveSibling("${path.fileName}.1"), REPLACE_EXISTING)
      val line = "${LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)} ${message.replace('\n', ' ')}\n"
      Files.writeString(path, line, CREATE, APPEND)
    } catch (e: IOException) {
      System.err.println("nikol: could not write $path: $e")
    }
  }
}
