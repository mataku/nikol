package io.github.mataku.nikol.app.persist

import io.github.mataku.nikol.platform.file.isInInstalledApp
import java.io.File
import java.security.MessageDigest

/** Which copy of the app runs: a development build keeps files and a terminal server of its own, apart from those of the installed app. */
object AppCopy {
  /** Null for the app in /Applications, and otherwise a tag of this copy's place, for the files that must not be shared with it. */
  fun tag(executable: File? = terminalServer() ?: System.getProperty("user.dir")?.let(::File)): String? {
    val path = executable?.canonicalPath ?: return "unknown"
    if (isInInstalledApp(path)) return null
    return MessageDigest.getInstance("SHA-256").digest(path.toByteArray()).take(6).joinToString("") { "%02x".format(it) }
  }

  /** The terminal server this copy ships, or the one given for development and tests. */
  fun terminalServer(): File? {
    val path = System.getProperty("nikol.terminalServer")
      ?: System.getProperty("compose.application.resources.dir")?.let { "$it/$EXECUTABLE" }
      ?: return null
    return File(path).takeIf { it.canExecute() }
  }

  private const val EXECUTABLE = "nikol-terminal-server"
}
