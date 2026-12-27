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
 * by nikol at a restart or by the user from a shell's history, where the line that ran the script may stay. A start script's prompt lies here for the same reason.
 */
class ResumeScriptFolder(private val runs: Path, val folder: Path, private val wallClock: () -> Long = System::currentTimeMillis) : ResumeScripts {
  override fun isRunFolder(folder: String): Boolean = try {
    val path = Path.of(folder)
    path.isAbsolute && path.normalize() == path && path.parent == runs.toAbsolutePath().normalize() && Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)
  } catch (_: InvalidPathException) {
    false
  }

  fun promptPath(run: Int): String = folder.resolve("$run$PROMPT_SUFFIX").toString()

  override fun write(run: Int, script: String): String? = write(run, script, prompt = null)

  /** [write], with the [prompt] the script reads from [promptPath]. */
  fun write(run: Int, script: String, prompt: String?): String? {
    val name = "$run.sh"
    // Refused before anything is written: the path is typed into the worker's tab, where it could not be read as written.
    if (!typesQuoted(folder.resolve(name).toString())) return null
    // A folder that is a link is refused, as for the role templates: the script would be written, and run, wherever it points.
    if (Files.isSymbolicLink(folder)) return null
    return if (writeReplacingLinks(folder, prompt?.let { mapOf("$run$PROMPT_SUFFIX" to it) }.orEmpty() + (name to script))) folder.resolve(name).toString() else null
  }

  /** Removes the prompts of runs other than [kept], but not one written after [since], whose run may only be starting. */
  fun removePrompts(kept: Set<Int>, since: Long) {
    val names = kept.mapTo(HashSet()) { "$it$PROMPT_SUFFIX" }
    remove { it.fileName.toString().let { name -> name.endsWith(PROMPT_SUFFIX) && name !in names } && Files.getLastModifiedTime(it, LinkOption.NOFOLLOW_LINKS).toMillis() < since }
  }

  /** Removes scripts older than run folders are kept; links are removed, never followed. */
  fun removeOld() {
    val oldest = wallClock() - RunFolders.KEEP_MILLIS
    remove { Files.getLastModifiedTime(it, LinkOption.NOFOLLOW_LINKS).toMillis() < oldest }
  }

  private fun remove(isOld: (Path) -> Boolean) {
    try {
      if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) return
      Files.list(folder).use { files -> files.filter(isOld).forEach { Files.deleteIfExists(it) } }
    } catch (_: IOException) {
      return
    } catch (_: UncheckedIOException) {
      return
    }
  }

  private companion object {
    const val PROMPT_SUFFIX = ".md"
  }
}
