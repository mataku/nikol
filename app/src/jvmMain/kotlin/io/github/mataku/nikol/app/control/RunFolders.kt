package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.app.persist.defaultLayoutPath
import io.github.mataku.nikol.app.state.AppState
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

fun defaultRunsFolder(): Path = defaultLayoutPath().parent.resolve("runs")

/**
 * The folders of agent runs as the settings show them; both calls walk the files, so they belong off the UI thread. [owns] is whether this nikol
 * answers nikol agent: another one's runs are not in this state, so cleaning here would delete the folders of its workers.
 */
class RunFolders(
  val folder: Path,
  private val state: () -> AppState,
  private val owns: () -> Boolean = { true },
  private val wallClock: () -> Long = System::currentTimeMillis,
) {
  data class Usage(val folders: Int, val bytes: Long, val cleanable: Boolean)

  fun usage(): Usage {
    val runs = runFolders()
    return Usage(runs.size, runs.sumOf(::size), owns())
  }

  /**
   * Deletes the folders of earlier sessions' runs with their prompts, and returns how many folders went; links inside are removed, never followed. Every run of this session
   * keeps its folder, also after its tab closes, since the agent that started it may still wait for its report.
   */
  @OptIn(ExperimentalPathApi::class)
  fun clean(): Int {
    if (!owns()) return 0
    val kept = state().runs.values.mapTo(HashSet()) { Path.of(it.folder).toAbsolutePath().normalize() }
    val recent = wallClock() - STARTING_MILLIS
    startScriptFolder(folder).removePrompts(state().runs.keys.mapTo(HashSet()) { it.value }, recent)
    return runFolders()
      .filter { it.toAbsolutePath().normalize() !in kept }
      .count { folder ->
        try {
          if (Files.getLastModifiedTime(folder, LinkOption.NOFOLLOW_LINKS).toMillis() >= recent) return@count false
          folder.deleteRecursively()
          true
        } catch (_: IOException) {
          false
        }
      }
  }

  private fun runFolders(): List<Path> = try {
    if (!folder.isDirectory()) {
      emptyList()
    } else {
      Files.list(folder).use { paths -> paths.filter { Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS) }.toList() }
    }
  } catch (_: IOException) {
    emptyList()
  } catch (_: UncheckedIOException) {
    emptyList()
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

  companion object {
    const val KEEP_DAYS = 7
    const val KEEP_MILLIS = KEEP_DAYS * 24L * 60 * 60 * 1000
  }
}
