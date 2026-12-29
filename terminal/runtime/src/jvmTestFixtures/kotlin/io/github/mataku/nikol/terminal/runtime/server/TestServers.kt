package io.github.mataku.nikol.terminal.runtime.server

import io.github.mataku.nikol.platform.file.nativeFile
import java.io.File
import java.nio.file.Files

fun serverFolder(): File = Files.createTempDirectory("nk").toFile()

fun startServer(folder: File = serverFolder(), helper: String? = null): TerminalServerClient {
  return TerminalServerClient.start(checkNotNull(System.getProperty("nikol.terminalServer")), helper ?: nativeFile("ctty").absolutePath, folder.path)
}

/** What the server in [folder] wrote to its log, which a failing test shows: the server has no output of its own to show it in. */
fun serverLog(folder: File): String = File(folder, "log").takeIf { it.isFile }?.readText().orEmpty()
