package io.github.mataku.nikol.app.scheduler

import io.github.mataku.nikol.app.control.writeReplacingLinks
import io.github.mataku.nikol.app.delegation.PROMPT_FILE
import io.github.mataku.nikol.app.delegation.typesQuoted
import io.github.mataku.nikol.platform.file.FolderWatcher
import io.github.mataku.nikol.platform.file.nikolSupportFolder
import io.github.mataku.nikol.app.settings.SettingsFile
import io.github.mataku.nikol.app.state.Command
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors

private const val START_FILE = "start.sh"

/**
 * The task file next to settings.json, written through links as settings.json is so that a dotfiles link survives,
 * and each task's prompt and start script in a folder of Nikol's own.
 */
class SchedulerFolder(
  private val taskFile: Path,
  private val runs: Path = nikolSupportFolder().resolve("scheduler"),
  override val home: String = System.getProperty("user.home"),
  private val post: (Command) -> Unit,
) : SchedulerFiles,
  AutoCloseable {
  private val writer = Executors.newSingleThreadExecutor { Thread(it, "nikol-scheduler-save").apply { isDaemon = true } }
  private val watcher = FolderWatcher("nikol-scheduler-watch", { it.fileName?.toString() == taskFile.fileName.toString() }) { post(read()) }

  val path: Path get() = taskFile

  fun start() {
    taskFile.parent?.let { watcher.watch(setOf(it)) }
    post(read())
  }

  // A file that exists but cannot be read is reported rather than taken as empty, so that a save never replaces it.
  private fun read(): Command.SchedulerFileRead = try {
    Command.SchedulerFileRead(SettingsFile(taskFile).read())
  } catch (e: IOException) {
    Command.SchedulerFileRead(null, failure = "$TASK_FILE_NAME could not be read: ${e.message}")
  }

  override fun runFolder(task: String): String = runs.resolve(task).toString()

  override fun writeLaunch(task: String, prompt: String, script: String): String? {
    val folder = runs.resolve(task)
    // Refused before anything is written: the path is typed into the run's tab, where it could not be read as written.
    if (!typesQuoted(folder.resolve(START_FILE).toString())) return null
    // A folder that is a link is refused, as for the workers' scripts: the script would be written, and run, wherever it points.
    if (Files.isSymbolicLink(runs) || Files.isSymbolicLink(folder)) return null
    return if (writeReplacingLinks(folder, mapOf(PROMPT_FILE to prompt, START_FILE to script))) folder.resolve(START_FILE).toString() else null
  }

  override fun save(text: String) {
    writer.execute {
      try {
        SettingsFile(taskFile).write(text)
        // Watched again: a folder that did not exist at start, and that the first save made, was skipped then.
        taskFile.parent?.let { watcher.watch(setOf(it)) }
      } catch (e: IOException) {
        post(Command.SchedulerSaveFailed("Could not save $TASK_FILE_NAME: ${e.message}"))
      }
    }
  }

  override fun close() {
    watcher.close()
    writer.shutdown()
  }
}
