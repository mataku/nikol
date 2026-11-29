package io.github.mataku.nikol.control

import io.github.mataku.nikol.state.AppState
import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.io.path.isDirectory

// A folder made in the last minute may belong to a run that has not reached the state yet: the service makes the folder before the tab opens.
private const val STARTING_MILLIS = 60_000L

/** The folders of agent runs as the settings show them; both calls walk the files, so they belong off the UI thread. */
class RunFolders(val folder: Path, private val state: () -> AppState, private val wallClock: () -> Long = System::currentTimeMillis) {
  data class Usage(val folders: Int, val bytes: Long)

  fun usage(): Usage {
    val runs = runFolders()
    return Usage(runs.size, runs.sumOf(::size))
  }

  /** Deletes the folders of runs whose tab has closed, and returns how many went; links inside are removed, never followed. */
  @OptIn(ExperimentalPathApi::class)
  fun clean(): Int {
    val state = state()
    val openTabs = state.workspaces.flatMapTo(HashSet()) { workspace -> workspace.tabs.map { it.id } }
    val kept = state.runs.values.filter { it.tab in openTabs }.mapTo(HashSet()) { Path.of(it.folder).toAbsolutePath().normalize() }
    val recent = wallClock() - STARTING_MILLIS
    return runFolders()
      .filter { it.toAbsolutePath().normalize() !in kept }
      .filter { Files.getLastModifiedTime(it, LinkOption.NOFOLLOW_LINKS).toMillis() < recent }
      .count { folder ->
        try {
          folder.deleteRecursively()
          true
        } catch (_: IOException) {
          false
        }
      }
  }

  private fun runFolders(): List<Path> {
    if (!folder.isDirectory()) return emptyList()
    return Files.list(folder).use { paths -> paths.filter { Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS) }.toList() }
  }

  private fun size(folder: Path): Long = try {
    Files.walk(folder).use { paths ->
      paths.filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }.mapToLong { Files.size(it) }.sum()
    }
  } catch (_: IOException) {
    0
  } catch (_: UncheckedIOException) {
    0
  }
}
