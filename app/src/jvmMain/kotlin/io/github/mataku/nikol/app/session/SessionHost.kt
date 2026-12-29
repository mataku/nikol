package io.github.mataku.nikol.app.session

import io.github.mataku.nikol.platform.process.Libc
import io.github.mataku.nikol.app.state.KeptTerminals
import io.github.mataku.nikol.app.state.TerminalEvent
import io.github.mataku.nikol.app.state.TerminalHost
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalProbe
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.PasteResult
import io.github.mataku.nikol.terminal.runtime.process.TerminalProcess
import io.github.mataku.nikol.settings.core.terminal.Theme
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class SessionHost(
  @Volatile private var theme: Theme,
  private val keptServer: KeptServer = KeptServer.None,
  private val foregrounds: ForegroundWatch? = null,
  private val newProcess: (directory: String?) -> TerminalProcess,
) : TerminalHost {
  private val sessions = ConcurrentHashMap<TerminalId, TerminalSession>()
  private val submits = Executors.newSingleThreadScheduledExecutor { Thread(it, "terminal-submit").apply { isDaemon = true } }

  @Volatile
  private var lastSize: GridSize? = null

  // Every tab draws with the same font, so a new tab's cells are the size the last resize reported.
  @Volatile
  private var lastCell: Pair<Int, Int> = 0 to 0

  private fun resized(size: GridSize, cellWidth: Int, cellHeight: Int) {
    lastSize = size
    if (cellWidth > 0 && cellHeight > 0) lastCell = cellWidth to cellHeight
  }

  // Attaches started together, since each waits for the server to encode a snapshot and for its bytes; the tabs are then created one by one.
  private val prepared = ConcurrentHashMap<String, CompletableFuture<KeptServer.Reattached?>>()

  override fun create(id: TerminalId, size: GridSize?, directory: String?, input: String?, live: String?, events: (TerminalEvent) -> Unit) {
    val gridSize = size ?: lastSize ?: GridSize.DEFAULT
    if (live != null && reattach(id, gridSize, live, events)) return
    val process = newProcess(directory?.takeIf { File(it).isAbsolute })
    val (cellWidth, cellHeight) = lastCell
    val session = TerminalSession(
      process, gridSize, theme, onResized = ::resized, mayChangeForeground = { foregrounds?.changed(id) }, cellWidth = cellWidth, cellHeight = cellHeight, events = events,
    )
    sessions[id] = session
    session.start()
    foregrounds?.add(id, session)
    if (input != null) session.input(input.encodeToByteArray())
  }

  // False when the server cannot be reached, and the tab then starts a new shell; a terminal the server no longer has ends the tab, as its exit would have.
  // A live not prepared is taken as out of reach rather than attached here: this runs on the UI thread, and an attach waits for the server's snapshot.
  private fun reattach(id: TerminalId, size: GridSize, live: String, events: (TerminalEvent) -> Unit): Boolean {
    when (val found = prepared.remove(live)?.join()) {
      null -> return false
      is KeptServer.Reattached.Ended -> events(TerminalEvent.Exited(found.code))
      is KeptServer.Reattached.Running -> {
        // A snapshot libghostty-vt cannot read leaves the program running for a later launch, and the tab starts a new shell.
        val session = try {
          TerminalSession(found.process, size, theme, onResized = ::resized, snapshot = found.snapshot, mayChangeForeground = { foregrounds?.changed(id) }, events = events)
        } catch (e: IllegalStateException) {
          System.err.println("nikol: cannot show a kept terminal: ${e.message}")
          found.leave()
          return false
        }
        sessions[id] = session
        events(TerminalEvent.Replayed(found.events))
        val (title, reported) = session.titleAndDirectory()
        if (title.isNotEmpty()) events(TerminalEvent.TitleChanged(title))
        if (reported.isNotEmpty()) events(TerminalEvent.DirectoryChanged(reported))
        session.start()
        foregrounds?.add(id, session)
      }
    }
    return true
  }

  override fun kept(): KeptTerminals = keptServer.kept()

  override fun prepare(lives: Set<String>, size: GridSize?, ready: () -> Unit) {
    val gridSize = size ?: lastSize ?: GridSize.DEFAULT
    val theme = theme
    val attaches = lives.map { live ->
      CompletableFuture.supplyAsync({ keptServer.attach(live, gridSize, theme) }, attaching)
        .exceptionally { e ->
          // Taken as out of reach: join() would rethrow it on the UI thread, halfway through building the restored tabs.
          System.err.println("nikol: cannot attach a kept terminal: ${e.message}")
          null
        }
        .also { prepared[live] = it }
    }
    CompletableFuture.allOf(*attaches.toTypedArray()).whenComplete { _, _ -> ready() }
  }

  override fun keepOnQuit() = keptServer.keepOnQuit()

  override fun discard(lives: Set<String>) {
    if (lives.isNotEmpty()) keptServer.discard(lives)
  }

  override fun close(id: TerminalId) {
    sessions[id]?.close()
  }

  override fun release(id: TerminalId) {
    foregrounds?.remove(id)
    sessions.remove(id)?.release()
  }

  override fun selectedText(id: TerminalId): String? = sessions[id]?.selectedText()

  override fun paste(id: TerminalId, text: String, allowUnsafe: Boolean): PasteResult =
    sessions[id]?.paste(text, allowUnsafe) ?: PasteResult.NOTHING

  // Return goes in a moment after the paste: a TUI that tells pastes from typing by timing, as Codex does, could take it as part of the paste.
  // The foreground is asked on the submit thread rather than the caller's, which is the UI thread, since for a kept tab it is a round trip to the terminal server.
  override fun submit(id: TerminalId, text: String) {
    val session = sessions[id] ?: return
    submits.execute {
      // Typed into a shell, the text would run as a command.
      if (!agentInFront(id, session)) return@execute
      session.paste(text, allowUnsafe = true)
      // Checked again for the Return: an agent that exits in the delay would hand it to the shell, which would run the pasted text.
      submits.schedule(
        { if (agentInFront(id, session)) session.input("\r".encodeToByteArray()) },
        SUBMIT_DELAY_MILLIS,
        TimeUnit.MILLISECONDS,
      )
    }
  }

  // On the submit thread, as for submit: for a kept tab the foreground is a round trip to the terminal server.
  // Sent from the app rather than by the server: a new message would change the protocol's version, and an updated app would leave a running server, with the programs it kept, alone.
  override fun endForeground(id: TerminalId) {
    val session = sessions[id] ?: return
    submits.execute {
      val front = session.currentForeground()?.takeIf { !it.isShell && it.group > 1 } ?: return@execute
      Libc.kill.invoke(-front.group, Libc.SIGTERM)
    }
  }

  private fun agentInFront(id: TerminalId, session: TerminalSession): Boolean = sessions[id] === session && session.currentForeground()?.isShell == false

  override fun find(id: TerminalId, query: String?) {
    sessions[id]?.find(query)
  }

  override fun findStep(id: TerminalId, older: Boolean) {
    sessions[id]?.findStep(older)
  }

  override fun probe(id: TerminalId): TerminalProbe? = sessions[id]?.probe()

  /** May be called from any thread; asks the system less than [probe]. */
  fun shellProcessId(id: TerminalId): Int? = sessions[id]?.shellProcessId()

  /** May be called from any thread; the working directory alone, without the foreground program that [probe] asks a kept tab's server for. */
  override fun directory(id: TerminalId): String? = sessions[id]?.directory()

  override fun size(id: TerminalId): GridSize? = sessions[id]?.gridSize()

  override fun setTheme(theme: Theme) {
    this.theme = theme
    sessions.values.forEach { it.setTheme(theme) }
  }

  fun session(id: TerminalId): TerminalSession? = sessions[id]

  fun checkForegrounds() = sessions.values.forEach { it.checkForeground() }

  private companion object {
    const val SUBMIT_DELAY_MILLIS = 300L
    const val ATTACH_THREADS = 4

    val attaching = Executors.newFixedThreadPool(ATTACH_THREADS) { Thread(it, "terminal-attach").apply { isDaemon = true } }
  }
}
