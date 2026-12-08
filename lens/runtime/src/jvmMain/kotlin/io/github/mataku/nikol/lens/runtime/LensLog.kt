package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.platform.file.nikolLogFolder
import io.github.mataku.nikol.lens.core.visibleText
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.APPEND
import java.nio.file.StandardOpenOption.CREATE
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.io.path.createDirectories
import kotlin.io.path.exists

fun defaultLensLogPath(): Path = nikolLogFolder().resolve("lenses.log")

/**
 * Lens errors, one line each, since an app opened from the Dock or Finder has no visible stderr and a lens that fails before it draws
 * shows nothing in the window. At [maxBytes] the file moves to `lenses.log.1`, so it never grows without end.
 */
class LensLog(private val path: Path, private val maxBytes: Long = 1024 * 1024) {
  @Synchronized
  fun write(message: String) {
    val line = logLine(message)
    System.err.println("nikol: lens $line")
    try {
      path.parent.createDirectories()
      if (path.exists() && Files.size(path) > maxBytes) Files.move(path, path.resolveSibling("${path.fileName}.1"), REPLACE_EXISTING)
      Files.writeString(path, "${LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)} $line\n", CREATE, APPEND)
    } catch (e: IOException) {
      System.err.println("nikol: could not write $path: $e")
    }
  }
}

// A message holds text from lenses, such as console lines and manifest names, so control characters become spaces: escape sequences would run in a terminal
// that shows the log, and a line break or carriage return would forge a line of its own.
internal fun logLine(message: String): String = visibleText(message).replace(CONTROL, " ")

// C0, DEL and C1, a tab included, which a one-line entry does not need.
private val CONTROL = Regex("[\\u0000-\\u001f\\u007f-\\u009f]")
