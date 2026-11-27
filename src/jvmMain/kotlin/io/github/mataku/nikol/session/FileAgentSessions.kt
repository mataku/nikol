package io.github.mataku.nikol.session

import io.github.mataku.nikol.persist.AgentApp
import io.github.mataku.nikol.persist.AgentSession
import io.github.mataku.nikol.persist.AgentSessions
import io.github.mataku.nikol.persist.CLAUDE_LOCATION_VARIABLES
import io.github.mataku.nikol.persist.claudeConfigDirectory
import io.github.mataku.nikol.persist.CodexThread
import io.github.mataku.nikol.persist.claudeSession
import io.github.mataku.nikol.persist.codexThread
import io.github.mataku.nikol.persist.codexThreadDirectory
import io.github.mataku.nikol.persist.isSessionId
import io.github.mataku.nikol.process.ProcessInfo
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.Path
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.streams.asSequence

private const val FIRST_LINE_LIMIT = 1 shl 20
private const val CLAUDE_RECORD_LIMIT = 64L * 1024
private const val CODEX_SESSIONS_DEPTH = 4

interface ProcessLookup {
  fun startMillis(pid: Int): Long?

  fun directory(pid: Int): String?

  /** Only the [names] variables of the process's environment, or null when it cannot be read. */
  fun environment(pid: Int, names: Set<String>): Map<String, String>?

  object System : ProcessLookup {
    override fun startMillis(pid: Int): Long? = ProcessInfo.startMillis(pid)

    override fun directory(pid: Int): String? = ProcessInfo.directory(pid)

    override fun environment(pid: Int, names: Set<String>): Map<String, String>? = ProcessInfo.environment(pid, names)
  }
}

class FileAgentSessions(
  private val home: Path = Path(java.lang.System.getProperty("user.home")),
  private val processes: ProcessLookup = ProcessLookup.System,
) : AgentSessions {
  private val codexDirectories = ConcurrentHashMap<String, String>()

  override fun find(app: AgentApp, group: Int): AgentSession? = try {
    when (app) {
      AgentApp.CLAUDE_CODE -> claude(group)
      AgentApp.CODEX -> codex(group)
    }
  } catch (e: IOException) {
    java.lang.System.err.println("nikol: could not read the session of $app: $e")
    null
  }

  // CLAUDE_CONFIG_DIR moves every file of Claude Code, the session records and task lists included.
  private fun claude(pid: Int): AgentSession? {
    val started = processes.startMillis(pid) ?: return null
    val environment = processes.environment(pid, CLAUDE_LOCATION_VARIABLES).orEmpty()
    val config = claudeConfigDirectory(environment, home.toString())?.let(::Path) ?: return null
    val file = config.resolve("sessions/$pid.json")
    if (!file.isRegularFile(LinkOption.NOFOLLOW_LINKS) || Files.size(file) > CLAUDE_RECORD_LIMIT) return null
    val session = claudeSession(file.readText(), pid, started) ?: return null
    val tasks = session.id?.let { config.resolve("tasks/$it").toString() }
    return session.copy(tasks = tasks)
  }

  private fun codex(group: Int): AgentSession? {
    val started = processes.startMillis(group) ?: return null
    val directory = processes.directory(group) ?: return null
    val references = home.resolve(".codex/tui-thread-reference-capabilities")
    if (!Files.isDirectory(references)) return AgentSession(directory, null)
    val threads = references.listDirectoryEntries()
      .filter { isSessionId(it.name) }
      .map { CodexThread(it.name, it.getLastModifiedTime().toMillis(), null) }
      .filter { it.touchedMillis >= started }
      .map { it.copy(directory = codexDirectory(it.id)) }
    return AgentSession(directory, codexThread(threads, started, directory))
  }

  // A thread's directory never changes, and finding its rollout means walking every day of ~/.codex/sessions.
  private fun codexDirectory(id: String): String? {
    codexDirectories[id]?.let { return it }
    val sessions = home.resolve(".codex/sessions")
    if (!Files.isDirectory(sessions)) return null
    val rollout = Files.find(sessions, CODEX_SESSIONS_DEPTH, { path, attributes -> attributes.isRegularFile && path.name.endsWith("-$id.jsonl") })
      .use { it.asSequence().firstOrNull() } ?: return null
    val directory = codexThreadDirectory(firstLine(rollout)) ?: return null
    codexDirectories[id] = directory
    return directory
  }

  private fun firstLine(file: Path): String = Files.newBufferedReader(file).use { reader ->
    val line = StringBuilder()
    while (line.length < FIRST_LINE_LIMIT) {
      val c = reader.read()
      if (c < 0 || c == '\n'.code) break
      line.append(c.toChar())
    }
    line.toString()
  }
}
