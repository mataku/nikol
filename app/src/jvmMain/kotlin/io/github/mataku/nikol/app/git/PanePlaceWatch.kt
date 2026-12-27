package io.github.mataku.nikol.app.git

import io.github.mataku.nikol.platform.file.FolderWatcher
import io.github.mataku.nikol.platform.file.isAutomounted
import io.github.mataku.nikol.platform.file.reachesAutomounted
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.TerminalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import io.github.mataku.nikol.platform.file.readUntrusted
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.util.concurrent.Executors

/**
 * Keeps each terminal's [PanePlace] up to date on a thread of its own, and hands each change to [report].
 * [system] gives a terminal's working directory as the system has it, and is called on that thread.
 */
class PanePlaceWatch(
  states: Flow<AppState>,
  hostName: String,
  home: String,
  system: (TerminalId) -> String?,
  report: (Map<TerminalId, PanePlace?>) -> Unit,
) : AutoCloseable {
  private val thread = Executors.newSingleThreadExecutor { Thread(it, "nikol-pane-places").apply { isDaemon = true } }
  private val scope = CoroutineScope(thread.asCoroutineDispatcher())

  // Only HEAD is taken, since git writes its index into the same folder on every status; conflated, since only the last checkout needs reading.
  private val changes = Channel<Unit>(Channel.CONFLATED)
  private val watcher = FolderWatcher("nikol-pane-places-watch", { it.fileName?.toString() == "HEAD" }) { changes.trySend(Unit) }
  private val places = PanePlaces(home, system, ::isAutomounted, ::readGitFile, { folders -> watcher.watch(folders.mapNotNullTo(mutableSetOf(), ::pathOf)) }, report)

  init {
    scope.launch { states.map { it.placeDirectories(hostName) }.distinctUntilChanged().collect(places::follow) }
    scope.launch { for (change in changes) places.headsChanged() }
  }

  override fun close() {
    scope.cancel()
    watcher.close()
    thread.shutdown()
  }
}

// A worker can write the repository, so HEAD is read as an untrusted file, and what a `.git` file, `commondir` or a link names
// is kept off automounted roots here, where every read passes: the pane's own directory is checked before, but not where these lead.
internal fun readGitFile(path: String): String? = try {
  if (reachesAutomounted(path)) null else readUntrusted(Path.of(path), MAX_GIT_FILE_BYTES)?.takeUnless { it.cut }?.text
} catch (e: InvalidPathException) {
  null
}

private fun pathOf(folder: String): Path? = try {
  Path.of(folder)
} catch (e: InvalidPathException) {
  null
}

private const val MAX_GIT_FILE_BYTES = 4096
