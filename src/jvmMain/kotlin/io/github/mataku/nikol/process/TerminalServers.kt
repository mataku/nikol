package io.github.mataku.nikol.process

import io.github.mataku.nikol.ffi.nativeFile
import io.github.mataku.nikol.session.KeptServer
import io.github.mataku.nikol.state.KeptTerminals
import io.github.mataku.nikol.state.PastEvent
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.terminalserver.EndedTerminal
import io.github.mataku.nikol.terminalserver.RecordedEvent
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest

object TerminalServers : KeptServer {
  private var client: TerminalServerClient? = null

  // Busy or of another version: asked once per launch rather than for each new tab, since each Welcome takes the server's list of ended terminals.
  private var unavailable = false
  private var endedBefore: List<EndedTerminal>? = null

  @Synchronized
  fun current(): TerminalServerClient? {
    client?.takeIf { it.isAlive }?.let { return it }
    if (unavailable) return null
    val executable = executable() ?: return null
    val folder = folder(executable)
    // Busy for a moment after a quit that kept the programs, until the server sees the earlier app leave.
    var found = TerminalServerClient.find(folder.path)
    repeat(BUSY_RETRIES) {
      if (found != TerminalServerClient.Found.Busy) return@repeat
      Thread.sleep(BUSY_RETRY_MILLIS)
      found = TerminalServerClient.find(folder.path)
    }
    when (found) {
      is TerminalServerClient.Found.Running -> return found.client.also { client = it }
      TerminalServerClient.Found.Busy, is TerminalServerClient.Found.OtherVersion -> {
        unavailable = true
        return null
      }
      TerminalServerClient.Found.None -> Unit
    }
    if (endedBefore == null) endedBefore = readEnded(folder)
    return try {
      TerminalServerClient.start(executable.path, nativeFile("ctty").absolutePath, folder.path).also { client = it }
    } catch (e: IllegalStateException) {
      System.err.println("nikol: cannot start the terminal server: ${e.message}")
      null
    }
  }

  override fun kept(): KeptTerminals {
    val client = current() ?: return if (synchronized(this) { unavailable }) KeptTerminals.UNREACHABLE else KeptTerminals.NONE
    val ended = client.welcome.ended + endedBeforeLaunch()
    return KeptTerminals(client.welcome.running.mapTo(HashSet()) { it.live }, ended.associate { it.live to it.code })
  }

  override fun attach(live: String, size: GridSize, theme: Theme): KeptServer.Reattached? =
    synchronized(this) { client?.takeIf { it.isAlive } }?.let { reattach(it, live, size, theme) }

  // Never starts a server: with none running there is nothing to keep.
  override fun keepOnQuit() {
    synchronized(this) { client?.takeIf { it.isAlive } }?.keep(true)
  }

  override fun discard(lives: Set<String>) {
    synchronized(this) { client?.takeIf { it.isAlive } }?.let { discard(it, lives) }
  }

  /** Terminals that ended while the app was closed, from the server that ran them and has ended since; read once. */
  @Synchronized
  fun endedBeforeLaunch(): List<EndedTerminal> = endedBefore.orEmpty()

  // One folder per copy of the app: a development build must never reach the terminals of the copy the user works in.
  fun folder(executable: File): File =
    File(System.getProperty("user.home"), "Library/Application Support/nikol/" + (copyTag(executable)?.let { "server-$it" } ?: "server"))

  /** Null for the app in /Applications, and otherwise a tag of this copy's place, for the files that must not be shared with it. */
  fun copyTag(executable: File? = executable() ?: System.getProperty("user.dir")?.let(::File)): String? {
    val path = executable?.canonicalPath ?: return "unknown"
    if (path.startsWith("/Applications/nikol.app/")) return null
    return MessageDigest.getInstance("SHA-256").digest(path.toByteArray()).take(6).joinToString("") { "%02x".format(it) }
  }

  // Not trusted: a program could write it while the server is gone, so only lines of a live id and a number are taken, and only from a regular file.
  // Removed whatever it holds, so that a file that cannot be read is not tried again for every tab.
  internal fun readEnded(folder: File): List<EndedTerminal> {
    val file = File(folder, TerminalServerFolder.ENDED_FILE).toPath()
    val lines = try {
      if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > MAX_ENDED_BYTES) {
        emptyList()
      } else {
        Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS).use { it.readNBytes(MAX_ENDED_BYTES.toInt()) }.decodeToString().lines()
      }
    } catch (_: IOException) {
      emptyList()
    } finally {
      runCatching { Files.deleteIfExists(file) }
    }
    return lines.mapNotNull { line ->
      val (live, code) = line.split(' ').takeIf { it.size == 2 } ?: return@mapNotNull null
      val number = code.toIntOrNull() ?: return@mapNotNull null
      if (LIVE_ID.matches(live)) EndedTerminal(live, number) else null
    }
  }

  private fun executable(): File? {
    val path = System.getProperty("nikol.terminalServer")
      ?: System.getProperty("compose.application.resources.dir")?.let { "$it/$EXECUTABLE" }
      ?: return null
    return File(path).takeIf { it.canExecute() }
  }

  private const val EXECUTABLE = "nikol-terminal-server"
  private const val BUSY_RETRIES = 10
  private const val BUSY_RETRY_MILLIS = 200L
  private const val MAX_ENDED_BYTES = 1L shl 20
  private val LIVE_ID = Regex("[0-9a-f]{32}")
}

internal fun reattach(client: TerminalServerClient, live: String, size: GridSize, theme: Theme): KeptServer.Reattached =
  when (val attachment = RemoteProcess.attach(client, live, size, theme)) {
    is RemoteProcess.Attachment.Ended -> KeptServer.Reattached.Ended(attachment.code)
    is RemoteProcess.Attachment.Running ->
      KeptServer.Reattached.Running(attachment.process, attachment.snapshot, attachment.events.events.mapNotNull(::pastEvent), attachment.process::leave)
  }

internal fun discard(client: TerminalServerClient, lives: Set<String>) = lives.forEach(client::discard)

private fun pastEvent(event: RecordedEvent): PastEvent? = when (event) {
  is RecordedEvent.Status -> ProgramStatus.State.entries.getOrNull(event.state)?.let { state ->
    PastEvent.Status(
      event.ageMillis,
      ProgramStatus(
        state = state,
        kind = ProgramStatus.Kind.entries.getOrNull(event.kind) ?: ProgramStatus.Kind.NONE,
        progress = event.progress.takeIf { it >= 0 },
        id = event.id,
        app = event.app,
        title = event.title,
        message = event.message,
      ),
    )
  }

  is RecordedEvent.Prompt -> PastEvent.Prompt(event.ageMillis)
  is RecordedEvent.Foreground -> PastEvent.Foreground(event.ageMillis, event.process, event.isShell)
  is RecordedEvent.Detached -> PastEvent.Detached(event.ageMillis)
}

object TerminalServerFolder {
  const val ENDED_FILE = "ended"
}
