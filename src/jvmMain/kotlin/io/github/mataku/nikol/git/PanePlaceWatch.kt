package io.github.mataku.nikol.git

import io.github.mataku.nikol.mod.FolderWatcher
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.TerminalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.Executors

/** Keeps each terminal's [PanePlace] up to date on a thread of its own, and hands each change to [report]. */
class PanePlaceWatch(
  states: Flow<AppState>,
  hostName: String,
  home: String,
  report: (Map<TerminalId, PanePlace?>) -> Unit,
) : AutoCloseable {
  private val thread = Executors.newSingleThreadExecutor { Thread(it, "nikol-pane-places").apply { isDaemon = true } }
  private val scope = CoroutineScope(thread.asCoroutineDispatcher())

  // Only HEAD is taken, since git writes its index into the same folder on every status; conflated, since only the last checkout needs reading.
  private val changes = Channel<Unit>(Channel.CONFLATED)
  private val watcher = FolderWatcher("nikol-pane-places-watch", { it.fileName?.toString() == "HEAD" }) { changes.trySend(Unit) }
  private val places = PanePlaces(home, ::readGitFile, { folders -> watcher.watch(folders.mapNotNullTo(mutableSetOf(), ::pathOf)) }, report)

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

// Opened without following a link and read into a fixed buffer, not checked first and then read by path: a worker can write the repository, and could swap HEAD
// for a link to /dev/zero between the check and the read. A FIFO swapped in after the check still blocks the open; that stops only this thread, not the window.
internal fun readGitFile(path: String): String? = try {
  val file = Path.of(path)
  if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
    null
  } else {
    Files.newByteChannel(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS).use { channel ->
      val buffer = ByteBuffer.allocate(MAX_GIT_FILE_BYTES + 1)
      while (buffer.hasRemaining()) {
        if (channel.read(buffer) < 0) break
      }
      if (buffer.position() > MAX_GIT_FILE_BYTES) null else String(buffer.array(), 0, buffer.position(), Charsets.UTF_8)
    }
  }
} catch (e: IOException) {
  null
} catch (e: InvalidPathException) {
  null
}

private fun pathOf(folder: String): Path? = try {
  Path.of(folder)
} catch (e: InvalidPathException) {
  null
}

private const val MAX_GIT_FILE_BYTES = 4096
