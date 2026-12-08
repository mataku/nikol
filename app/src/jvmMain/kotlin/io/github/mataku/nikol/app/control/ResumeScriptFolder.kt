package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.app.delegation.ResumeScripts
import io.github.mataku.nikol.app.delegation.typesQuoted
import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption
import java.nio.file.Path

fun defaultResumeScriptFolder(): ResumeScriptFolder = ResumeScriptFolder(defaultRunsFolder(), defaultRunsFolder().resolveSibling("resume"))

fun defaultStartScriptFolder(): ResumeScriptFolder = startScriptFolder(defaultRunsFolder())

fun startScriptFolder(runs: Path): ResumeScriptFolder = ResumeScriptFolder(runs, runs.resolveSibling("start"))

/**
 * The scripts that start workers, or resume them after a restart, in [folder], a folder of nikol's own beside the run folders in [runs].
 * Not in the run's folder: a Codex worker may write there, and could leave a link or a script of its own to be run outside its sandbox,
 * by nikol at a restart or by the user from a shell's history, where the line that ran the script may stay.
 */
class ResumeScriptFolder(private val runs: Path, val folder: Path, private val wallClock: () -> Long = System::currentTimeMillis) : ResumeScripts {
  override fun isRunFolder(folder: String): Boolean = try {
    val path = Path.of(folder)
    path.isAbsolute && path.normalize() == path && path.parent == runs.toAbsolutePath().normalize() && Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)
  } catch (_: InvalidPathException) {
    false
  }

  override fun write(run: Int, script: String): String? {
    val name = "$run.sh"
    // Refused before anything is written: the path is typed into the worker's tab, where it could not be read as written.
    if (!typesQuoted(folder.resolve(name).toString())) return null
    // A folder that is a link is refused, as for the role templates: the script would be written, and run, wherever it points.
    if (Files.isSymbolicLink(folder)) return null
    return if (writeReplacingLinks(folder, mapOf(name to script))) folder.resolve(name).toString() else null
  }

  /** Removes scripts older than run folders are kept; links are removed, never followed. */
  fun removeOld() {
    val oldest = wallClock() - RunFolders.KEEP_MILLIS
    try {
      if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) return
      Files.list(folder).use { scripts ->
        scripts.filter { Files.getLastModifiedTime(it, LinkOption.NOFOLLOW_LINKS).toMillis() < oldest }.forEach { Files.deleteIfExists(it) }
      }
    } catch (_: IOException) {
      return
    } catch (_: UncheckedIOException) {
      return
    }
  }
}
