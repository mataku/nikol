package io.github.mataku.nikol.app.lens

import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.concurrent.thread

/** Starts `nikol-lens-server`, which runs every lens's JavaScript outside the app; see docs/development/lens-server.md. */
object LensServerProcess {
  private const val EXECUTABLE = "nikol-lens-server"

  // Found as the terminal server is: a path given for development and tests, or the one shipped in the app's resources.
  private val executable: File? by lazy {
    val path = System.getProperty("nikol.lensServer")
      ?: System.getProperty("compose.application.resources.dir")?.let { "$it/$EXECUTABLE" }
      ?: return@lazy null
    File(path)
  }

  /** [log] takes what the server prints, a line at a time; it may hold anything, since a lens could take the server over. */
  fun start(log: (String) -> Unit): Process {
    val file = executable?.takeIf { it.exists() } ?: throw IOException("there is no $EXECUTABLE in the app")
    // Told apart from a missing file: a build that copied it without its mode bits once left it there, unable to run.
    if (!file.canExecute()) throw IOException("$EXECUTABLE in the app cannot be run: it is not executable")
    val path = file.path
    // The app's own id, since a server started after the app ended would otherwise take launchd as the parent it waits on.
    // Not moved to the platform code: it starts a program nikol ships, the same way on every OS.
    @Suppress("PlatformApi")
    val builder = ProcessBuilder(path, "--parent", ProcessHandle.current().pid().toString())
    // The server needs no variable, and the user's shell may hold secrets, such as API keys, that a lens's process has no business holding.
    builder.environment().clear()
    return builder.start().also { process ->
      thread(name = "nikol-lens-server-errors", isDaemon = true) { logLines(process.errorStream) { log("lens server: $it") } }
    }
  }
}

// Read to the end also past the limits: the server points its stdout here too, and a pipe nobody reads fills and stops every lens that prints.
internal fun logLines(stream: InputStream, log: (String) -> Unit) {
  var left = MAX_LOGGED_LINES
  val line = StringBuilder()
  fun end() {
    if (line.isNotEmpty() && left > 0) {
      log(line.toString())
      if (--left == 0) log("more of its output is left out")
    }
    line.clear()
  }
  try {
    stream.bufferedReader().use { reader ->
      while (true) {
        val next = reader.read()
        if (next < 0) break
        if (next == '\n'.code) end() else if (line.length < MAX_LOGGED_CHARS) line.append(next.toChar())
      }
    }
  } catch (_: IOException) {
    // The server was ended.
  }
  end()
}

private const val MAX_LOGGED_LINES = 200
private const val MAX_LOGGED_CHARS = 1000
