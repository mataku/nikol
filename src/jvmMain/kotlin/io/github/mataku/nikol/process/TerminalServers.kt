package io.github.mataku.nikol.process

import io.github.mataku.nikol.ffi.nativeFile
import java.io.File

object TerminalServers {
  private var client: TerminalServerClient? = null

  @Synchronized
  fun current(): TerminalServerClient? {
    client?.takeIf { it.isAlive }?.let { return it }
    val executable = executable() ?: return null
    return try {
      TerminalServerClient.start(executable.path, nativeFile("ctty").absolutePath).also { client = it }
    } catch (e: IllegalStateException) {
      System.err.println("nikol: cannot start the terminal server: ${e.message}")
      null
    }
  }

  private fun executable(): File? {
    val path = System.getProperty("nikol.terminalServer")
      ?: System.getProperty("compose.application.resources.dir")?.let { "$it/$EXECUTABLE" }
      ?: return null
    return File(path).takeIf { it.canExecute() }
  }

  private const val EXECUTABLE = "nikol-terminal-server"
}
