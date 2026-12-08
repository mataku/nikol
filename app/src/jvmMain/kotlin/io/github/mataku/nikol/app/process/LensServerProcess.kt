package io.github.mataku.nikol.app.process

import java.io.File
import java.io.IOException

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

  fun start(): Process {
    val file = executable?.takeIf { it.exists() } ?: throw IOException("there is no $EXECUTABLE in the app")
    // Told apart from a missing file: a build that copied it without its mode bits once left it there, unable to run.
    if (!file.canExecute()) throw IOException("$EXECUTABLE in the app cannot be run: it is not executable")
    val path = file.path
    // The app's own id, since a server started after the app ended would otherwise take launchd as the parent it waits on.
    val builder = ProcessBuilder(path, "--parent", ProcessHandle.current().pid().toString())
    // Its stderr is passed on rather than piped: the server points its stdout there too, and a pipe nobody reads fills and stops every lens that prints.
    builder.redirectError(ProcessBuilder.Redirect.INHERIT)
    // The server needs no variable, and the user's shell may hold secrets, such as API keys, that a lens's process has no business holding.
    builder.environment().clear()
    return builder.start()
  }
}
