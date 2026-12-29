package io.github.mataku.nikol.app.session

import io.github.mataku.nikol.app.persist.AppCopy
import io.github.mataku.nikol.terminal.runtime.server.ServerLookup
import io.github.mataku.nikol.terminal.runtime.server.readEnded
import io.github.mataku.nikol.terminal.runtime.server.RemoteProcess
import io.github.mataku.nikol.terminal.runtime.server.TerminalServerClient
import io.github.mataku.nikol.platform.file.nikolSupportFolder
import io.github.mataku.nikol.platform.file.nativeFile
import io.github.mataku.nikol.app.state.KeptTerminals
import io.github.mataku.nikol.app.state.PastEvent
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.protocol.EndedTerminal
import io.github.mataku.nikol.terminal.protocol.RecordedEvent
import java.io.File

object TerminalServers : KeptServer {
  @Volatile
  private var endedBefore: List<EndedTerminal>? = null

  // Built once: the executable and its folder do not change during a launch.
  private val lookup: ServerLookup? by lazy {
    val executable = AppCopy.terminalServer() ?: return@lazy null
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
    alive()?.let { lives.forEach(it::discard) }
  }

  /** Terminals that ended while the app was closed, from the server that ran them and has ended since; read once. */
  private fun endedBeforeLaunch(): List<EndedTerminal> = endedBefore.orEmpty()

  // One folder per copy of the app: a development build must never reach the terminals of the copy the user works in.
  fun folder(executable: File): File =
    nikolSupportFolder().resolve(AppCopy.tag(executable)?.let { "server-$it" } ?: "server").toFile()
}

internal fun reattach(client: TerminalServerClient, live: String, size: GridSize, theme: Theme): KeptServer.Reattached =
  when (val attachment = RemoteProcess.attach(client, live, size, theme)) {
    is RemoteProcess.Attachment.Ended -> KeptServer.Reattached.Ended(attachment.code)
    is RemoteProcess.Attachment.Running ->
      KeptServer.Reattached.Running(attachment.process, attachment.snapshot, attachment.events.events.mapNotNull(::pastEvent), attachment.process::leave)
  }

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
