package io.github.mataku.nikol.terminal.runtime.server

import io.github.mataku.nikol.platform.file.readUntrusted
import io.github.mataku.nikol.terminal.protocol.EndedTerminal
import java.io.File
import java.nio.file.Files

/** Where a server writes the exits it could not tell an app, as its own ENDED_FILE says. */
internal const val ENDED_FILE = "ended"
private const val MAX_ENDED_BYTES = 1 shl 20
private val LIVE_ID = Regex("[0-9a-f]{32}")

/** The terminals the server in [folder] wrote down as ended before it went, and no longer: the file is removed. */
// Not trusted: a program could write it while the server is gone, so only lines of a live id and a number are taken, and only from a regular file.
// Removed whatever it holds, so that a file that cannot be read is not tried again for every tab.
fun readEnded(folder: File): List<EndedTerminal> {
  val file = File(folder, ENDED_FILE).toPath()
  val lines = try {
    readUntrusted(file, MAX_ENDED_BYTES)?.takeUnless { it.cut }?.text?.lines().orEmpty()
  } finally {
    val _ = runCatching { Files.deleteIfExists(file) }
  }
  return lines.mapNotNull { line ->
    val (live, code) = line.split(' ').takeIf { it.size == 2 } ?: return@mapNotNull null
    val number = code.toIntOrNull() ?: return@mapNotNull null
    if (LIVE_ID.matches(live)) EndedTerminal(live, number) else null
  }
}
