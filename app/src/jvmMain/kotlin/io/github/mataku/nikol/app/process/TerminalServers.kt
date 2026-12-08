package io.github.mataku.nikol.app.process

import io.github.mataku.nikol.platform.file.nikolSupportFolder
import io.github.mataku.nikol.app.ffi.nativeFile
import io.github.mataku.nikol.app.session.KeptServer
import io.github.mataku.nikol.app.state.KeptTerminals
import io.github.mataku.nikol.app.state.PastEvent
import io.github.mataku.nikol.app.terminal.GridSize
import io.github.mataku.nikol.app.terminal.ProgramStatus
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.protocol.EndedTerminal
import io.github.mataku.nikol.terminal.protocol.RecordedEvent
import io.github.mataku.nikol.platform.file.readUntrusted
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

object TerminalServers : KeptServer {
  @Volatile
  private var endedBefore: List<EndedTerminal>? = null

  // Built once: the executable and its folder do not change during a launch.
  private val lookup: ServerLookup? by lazy {
    val executable = executable() ?: return@lazy null
    val folder = folder(executable)
    ServerLookup(
      find = { TerminalServerClient.find(folder.path) },
      start = {
        if (endedBefore == null) endedBefore = readEnded(folder)
        TerminalServerClient.start(executable.path, nativeFile("ctty").absolutePath, folder.path)
      },
    )
  }

  fun current(): TerminalServerClient? = lookup?.current()

  private fun alive(): TerminalServerClient? = lookup?.alive()

  override fun kept(): KeptTerminals {
    val client = current() ?: return if (lookup?.unavailable == true) KeptTerminals.UNREACHABLE else KeptTerminals.NONE
    val ended = client.welcome.ended + endedBeforeLaunch()
    return KeptTerminals(client.welcome.running.mapTo(HashSet()) { it.live }, ended.associate { it.live to it.code })
  }

  override fun attach(live: String, size: GridSize, theme: Theme): KeptServer.Reattached? =
    alive()?.let { reattach(it, live, size, theme) }

  // Never starts a server: with none running there is nothing to keep.
  override fun keepOnQuit() {
    alive()?.keep(true)
  }

  override fun discard(lives: Set<String>) {
    alive()?.let { discard(it, lives) }
  }

  /** Terminals that ended while the app was closed, from the server that ran them and has ended since; read once. */
  fun endedBeforeLaunch(): List<EndedTerminal> = endedBefore.orEmpty()

  // One folder per copy of the app: a development build must never reach the terminals of the copy the user works in.
  fun folder(executable: File): File =
    nikolSupportFolder().resolve(copyTag(executable)?.let { "server-$it" } ?: "server").toFile()

  /** Null for the app in /Applications, and otherwise a tag of this copy's place, for the files that must not be shared with it. */
  fun copyTag(executable: File? = executable() ?: System.getProperty("user.dir")?.let(::File)): String? {
    val path = executable?.canonicalPath ?: return "unknown"
    // Case ignored: the app was installed as nikol.app before it became Nikol.app, and a copy left under the old name must keep the same workspaces and kept programs.
    if (path.startsWith("/Applications/Nikol.app/", ignoreCase = true)) return null
    return MessageDigest.getInstance("SHA-256").digest(path.toByteArray()).take(6).joinToString("") { "%02x".format(it) }
  }

  // Not trusted: a program could write it while the server is gone, so only lines of a live id and a number are taken, and only from a regular file.
  // Removed whatever it holds, so that a file that cannot be read is not tried again for every tab.
  internal fun readEnded(folder: File): List<EndedTerminal> {
    val file = File(folder, TerminalServerFolder.ENDED_FILE).toPath()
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

  private fun executable(): File? {
    val path = System.getProperty("nikol.terminalServer")
      ?: System.getProperty("compose.application.resources.dir")?.let { "$it/$EXECUTABLE" }
      ?: return null
    return File(path).takeIf { it.canExecute() }
  }

  private const val EXECUTABLE = "nikol-terminal-server"
  private const val MAX_ENDED_BYTES = 1 shl 20
  private val LIVE_ID = Regex("[0-9a-f]{32}")
}

/** Finds the terminal server an earlier launch left, or starts one, and remembers for the launch when neither can be used. */
internal class ServerLookup(
  private val find: () -> TerminalServerClient.Found,
  private val start: () -> TerminalServerClient,
  // The server tells no one when the earlier app has left it, nor when it lets go of the folder's lock, so a busy server and a held folder are asked again after a pause.
  @Suppress("SleepCall") private val pause: (Long) -> Unit = Thread::sleep,
) {
  private var client: TerminalServerClient? = null

  // Busy or of another version: asked once per launch rather than for each new tab, since each Welcome takes the server's list of ended terminals.
  @Volatile
  var unavailable = false
    private set

  // Not unavailable: no server listened, so none kept programs, and restoring must resume the agents rather than leave the tabs as saved.
  // Not tried again in the launch: restoring asks on the UI thread, and a server that did not greet would hold it for the whole Welcome timeout once more.
  private var startFailed = false

  @Synchronized
  fun alive(): TerminalServerClient? = client?.takeIf { it.isAlive }

  @Synchronized
  fun current(): TerminalServerClient? {
    alive()?.let { return it }
    if (unavailable || startFailed) return null
    // Busy for a moment after a quit that kept the programs, until the server sees the earlier app leave.
    // A held folder shares the busy server's budget of pauses rather than having its own, so that the UI thread waits no longer than before.
    var pauses = 0
    while (true) {
      when (val found = find()) {
        is TerminalServerClient.Found.Running -> return found.client.also { client = it }
        is TerminalServerClient.Found.OtherVersion -> {
          unavailable = true
          return null
        }
        TerminalServerClient.Found.None -> try {
          return start().also { client = it }
        } catch (_: TerminalServerClient.FolderHeld) {
          // Asked again from find: the server holding the folder may still be listening, with programs to keep.
        } catch (e: IllegalStateException) {
          System.err.println("nikol: cannot start the terminal server: ${e.message}")
          startFailed = true
          return null
        }
        TerminalServerClient.Found.Busy -> Unit
      }
      // Unavailable rather than failed: a server holds the folder, and may run programs kept from before that this launch cannot reach.
      if (pauses == BUSY_RETRIES) {
        unavailable = true
        return null
      }
      pauses++
      pause(BUSY_RETRY_MILLIS)
    }
  }

  private companion object {
    const val BUSY_RETRIES = 10
    const val BUSY_RETRY_MILLIS = 200L
  }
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
