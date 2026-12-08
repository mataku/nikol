package io.github.mataku.nikol.app.persist

import io.github.mataku.nikol.platform.file.nikolSupportFolder
import io.github.mataku.nikol.platform.file.readAtMost
import io.github.mataku.nikol.app.process.TerminalServers
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

private const val CLOSE_WAIT_MILLIS = 2000L
private const val MAX_WINDOW_BYTES = 4096L
private val OWNER_ONLY = PosixFilePermissions.fromString("rw-------")

// Apart from workspaces.json, which Restore workspaces turns off by deleting it: the window's place is kept either way.
fun defaultWindowPath(): Path =
  nikolSupportFolder().resolve(TerminalServers.copyTag()?.let { "window-$it.json" } ?: "window.json")

// Read through readAtMost, so that a named pipe or a link to a device in its place cannot hold startup.
fun loadWindow(path: Path): SavedWindow? = try {
  WindowCodec.decode(readAtMost(path, MAX_WINDOW_BYTES))
} catch (_: NoSuchFileException) {
  null
} catch (e: IOException) {
  System.err.println("nikol: could not read $path: $e")
  null
}

/** Writes the main window's place off the caller's thread; places that arrive while a write waits are written together. */
class WindowFile(private val path: Path) {
  private val executor = Executors.newSingleThreadExecutor { Thread(it, "nikol-window").apply { isDaemon = true } }
  private var latest: SavedWindow? = null
  private var written: SavedWindow? = null
  private var queued = false
  private var closed = false

  // Ignored once closed: the window reports its place until it is disposed, which comes after the app closes this file.
  fun changed(window: SavedWindow): Unit = synchronized(this) {
    if (closed) return
    latest = window
    if (queued) return
    queued = true
    executor.execute(::writeLatest)
  }

  // The thread is a daemon so that it cannot keep the app alive, which means a write still waiting is lost unless the app waits for it here.
  fun close() {
    synchronized(this) { closed = true }
    executor.shutdown()
    executor.awaitTermination(CLOSE_WAIT_MILLIS, TimeUnit.MILLISECONDS)
  }

  private fun writeLatest() {
    val window = synchronized(this) {
      queued = false
      latest?.takeIf { it != written }
    } ?: return
    try {
      val directory = path.toAbsolutePath().parent.createDirectories()
      val temporary = Files.createTempFile(directory, "window", ".tmp", PosixFilePermissions.asFileAttribute(OWNER_ONLY))
      try {
        temporary.writeText(WindowCodec.encode(window))
        Files.move(temporary, path, ATOMIC_MOVE, REPLACE_EXISTING)
      } finally {
        Files.deleteIfExists(temporary)
      }
      synchronized(this) { written = window }
    } catch (e: IOException) {
      System.err.println("nikol: could not save the window's place to $path: $e")
    }
  }
}
