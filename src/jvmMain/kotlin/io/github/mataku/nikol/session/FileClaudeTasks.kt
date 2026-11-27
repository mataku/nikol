package io.github.mataku.nikol.session

import io.github.mataku.nikol.agent.AgentTask
import io.github.mataku.nikol.agent.MAX_TASKS
import io.github.mataku.nikol.agent.claudeTask
import io.github.mataku.nikol.agent.isTaskId
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import kotlin.io.path.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText

private const val TASK_FILE_LIMIT = 64L * 1024
private const val CACHED_LISTS = 16

/**
 * Reads a task list of Claude Code, one file per task in a directory such as `~/.claude/tasks/<session id>/`.
 * The directory comes from [io.github.mataku.nikol.persist.AgentSession.tasks].
 * A file is parsed again only when its size or modification time changed, since [read] runs every second.
 * Not thread safe: one caller reads at a time.
 */
class FileClaudeTasks {
  private class Parsed(val modified: FileTime, val size: Long, val task: AgentTask?)

  private val lists = object : LinkedHashMap<String, HashMap<String, Parsed>>(CACHED_LISTS, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<String, HashMap<String, Parsed>>) = size > CACHED_LISTS
  }

  fun read(list: String): List<AgentTask> {
    val directory = Path(list)
    if (!directory.isAbsolute) return emptyList()
    val parsed = lists.getOrPut(list) { HashMap() }
    if (!directory.isDirectory(LinkOption.NOFOLLOW_LINKS)) return emptyList()
    return try {
      val files = directory.listDirectoryEntries("*.json")
        .filter { isTaskId(it.name.removeSuffix(".json")) }
        .sortedBy { it.name.removeSuffix(".json").toLong() }
        .takeLast(MAX_TASKS)
      parsed.keys.retainAll(files.mapTo(HashSet()) { it.name })
      files.mapNotNull { task(it, parsed) }
    } catch (e: IOException) {
      System.err.println("nikol: could not read the tasks of a Claude Code session: $e")
      emptyList()
    }
  }

  // A file can go between listing and reading when the agent deletes its task. A link is not followed, so the list cannot point at other files.
  private fun task(file: Path, parsed: HashMap<String, Parsed>): AgentTask? = try {
    val attributes = Files.readAttributes(file, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
    val known = parsed[file.name]
    when {
      !attributes.isRegularFile || attributes.size() > TASK_FILE_LIMIT -> null
      known != null && known.modified == attributes.lastModifiedTime() && known.size == attributes.size() -> known.task
      else -> {
        val task = claudeTask(file.readText())?.takeIf { it.id.toString() == file.name.removeSuffix(".json") }
        parsed[file.name] = Parsed(attributes.lastModifiedTime(), attributes.size(), task)
        task
      }
    }
  } catch (_: IOException) {
    null
  }
}
