package io.github.mataku.nikol.app.persist

import io.github.mataku.nikol.platform.file.nikolSupportFolder
import io.github.mataku.nikol.platform.file.readAtMost
import io.github.mataku.nikol.app.process.TerminalServers

import io.github.mataku.nikol.app.state.LayoutSaver
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeText

private const val DEBOUNCE_MILLIS = 1000L
private const val SAVE_NOW_MILLIS = 2000L
private const val MIB = 1024 * 1024L

// Far over what hundreds of tabs write, each with its directory, title and agent session.
internal const val MAX_LAYOUT_BYTES = 4 * MIB
private val OWNER_ONLY = PosixFilePermissions.fromString("rw-------")

// A copy other than the installed app keeps its own: its tabs would not find the installed app's kept programs, and would resume their agents a second time.
fun defaultLayoutPath(): Path =
  nikolSupportFolder().resolve(TerminalServers.copyTag()?.let { "workspaces-$it.json" } ?: "workspaces.json")

// Read through readAtMost, so that a named pipe or a link to a device in its place cannot hold startup; a file over the limit is unusable, and kept as the backup.
fun loadLayout(path: Path): LayoutLoad = try {
  val text = readAtMost(path, MAX_LAYOUT_BYTES) ?: throw IOException("larger than ${MAX_LAYOUT_BYTES / MIB} MiB")
  LayoutCodec.load(text)
} catch (_: NoSuchFileException) {
  LayoutLoad.Missing
} catch (e: IOException) {
  System.err.println("nikol: could not read $path: $e")
  LayoutLoad.Unusable
}

class LayoutFile(private val path: Path, val load: LayoutLoad, private val debounceMillis: Long = DEBOUNCE_MILLIS) : LayoutSaver {
  private val executor = Executors.newSingleThreadScheduledExecutor { Thread(it, "nikol-layout").apply { isDaemon = true } }
  private val backup = path.resolveSibling("${path.fileName}.bak")
  private var needsBackUp = load == LayoutLoad.Unusable
  private var scheduled: ScheduledFuture<*>? = null

  // What the file holds since this app last wrote it, read and written on the executor alone: a change of state that the layout leaves out,
  // such as a subagent turning from working to idle, would otherwise rewrite the same file each second.
  private var written: SavedLayout? = null

  @Volatile
  var source: () -> SavedLayout? = { null }

  override fun changed(): Unit = synchronized(this) {
    if (scheduled?.isDone == false) return
    scheduled = executor.schedule({ source()?.let(::write) }, debounceMillis, TimeUnit.MILLISECONDS)
  }

  override fun saveNow(layout: SavedLayout) {
    synchronized(this) { scheduled?.cancel(false) }
    try {
      executor.submit { write(layout) }.get(SAVE_NOW_MILLIS, TimeUnit.MILLISECONDS)
    } catch (e: Exception) {
      System.err.println("nikol: could not save the workspaces to $path: $e")
    }
  }

  // The backup goes too: it can hold the same session ids and directories.
  override fun discard() {
    synchronized(this) { scheduled?.cancel(false) }
    executor.execute {
      try {
        written = null
        Files.deleteIfExists(path)
        Files.deleteIfExists(backup)
        needsBackUp = false
      } catch (e: IOException) {
        System.err.println("nikol: could not remove $path: $e")
      }
    }
  }

  // The thread is a daemon so that it cannot keep the app alive, which means a write still running is lost unless the app waits for it here.
  fun close() {
    executor.shutdown()
    executor.awaitTermination(SAVE_NOW_MILLIS, TimeUnit.MILLISECONDS)
  }

  private fun write(layout: SavedLayout) {
    if (layout == written && !needsBackUp) return
    try {
      val directory = path.toAbsolutePath().parent.createDirectories()
      if (needsBackUp) {
        if (path.exists()) {
          Files.move(path, backup, REPLACE_EXISTING)
          Files.setPosixFilePermissions(backup, OWNER_ONLY)
        }
        needsBackUp = false
      }
      val temporary = Files.createTempFile(directory, "workspaces", ".tmp", PosixFilePermissions.asFileAttribute(OWNER_ONLY))
      try {
        temporary.writeText(LayoutCodec.encode(layout))
        Files.move(temporary, path, ATOMIC_MOVE, REPLACE_EXISTING)
        written = layout
      } finally {
        Files.deleteIfExists(temporary)
      }
    } catch (e: IOException) {
      System.err.println("nikol: could not save the workspaces to $path: $e")
    }
  }
}
