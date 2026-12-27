package io.github.mataku.nikol.platform.file

import java.io.IOException
import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileSystems
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_DELETE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY
import java.nio.file.WatchKey
import kotlin.concurrent.thread

/**
 * Calls [onChange] when an entry of a watched folder that [accepts] takes is added, removed or written, after [onChangeIn] with that folder,
 * for a caller that watches several and looks only at the one that changed. Folders are not watched recursively.
 * On the JetBrains Runtime the watch service is backed by FSEvents (`sun.nio.fs.MacOSXWatchService`); the JDK's own macOS service
 * polls every few seconds instead, which only matters for tests run on another JDK.
 */
class FolderWatcher(name: String = "nikol-lens-watch", private val accepts: (Path) -> Boolean = { true }, private val onChangeIn: (Path) -> Unit = {}, private val onChange: () -> Unit) : AutoCloseable {
  private val service = FileSystems.getDefault().newWatchService()
  private val keys = mutableMapOf<Path, WatchKey>()

  @Volatile internal var afterBatch: () -> Unit = {}

  init {
    thread(name = name, isDaemon = true) {
      try {
        while (true) {
          val key = service.take()
          val changed = key.pollEvents().any { event -> (event.context() as? Path)?.let(accepts) ?: true }
          key.reset()
          if (changed) {
            (key.watchable() as? Path)?.let(onChangeIn)
            onChange()
          }
          afterBatch()
        }
      } catch (e: ClosedWatchServiceException) {
        // closed
      } catch (e: InterruptedException) {
        // closed
      }
    }
  }

  /**
   * Watches exactly [folders]; a folder that does not exist is skipped until a later call.
   * Returns those whose watch began with this call, one watched again after its watch ended included: what changed in them before is reported by nothing.
   */
  @Synchronized
  fun watch(folders: Set<Path>): Set<Path> {
    val added = HashSet<Path>()
    for ((folder, key) in keys.toMap()) {
      if (folder !in folders || !key.isValid) {
        key.cancel()
        keys.remove(folder)
      }
    }
    for (folder in folders) {
      if (folder in keys) continue
      try {
        keys[folder] = folder.register(service, ENTRY_CREATE, ENTRY_DELETE, ENTRY_MODIFY)
        added.add(folder)
      } catch (e: IOException) {
        // Missing or unreadable: the parent's watch reports when it appears.
      }
    }
    return added
  }

  @get:Synchronized
  val folders: Set<Path> get() = keys.keys.toSet()

  override fun close() {
    service.close()
  }
}
