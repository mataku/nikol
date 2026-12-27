package io.github.mataku.nikol.app.session

import io.github.mataku.nikol.app.persist.AgentApp
import io.github.mataku.nikol.app.persist.AgentSession
import io.github.mataku.nikol.app.persist.AgentSessions
import io.github.mataku.nikol.app.persist.CodexThread
import io.github.mataku.nikol.app.persist.claudeSession
import io.github.mataku.nikol.app.persist.codexThread
import io.github.mataku.nikol.app.persist.codexThreadDirectory
import io.github.mataku.nikol.app.persist.isSessionId
import io.github.mataku.nikol.platform.file.readUntrusted
import io.github.mataku.nikol.platform.file.readUntrustedLine
import io.github.mataku.nikol.platform.process.ProcessPlatform
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.Path
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.streams.asSequence

private const val FIRST_LINE_LIMIT = 1 shl 20
private const val CLAUDE_RECORD_LIMIT = 64 * 1024
private const val CODEX_SESSIONS_DEPTH = 4

interface ProcessLookup {
  fun startMillis(pid: Int): Long?

  fun directory(pid: Int): String?

  object System : ProcessLookup {
    override fun startMillis(pid: Int): Long? = ProcessPlatform.current.startMillis(pid)

    override fun directory(pid: Int): String? = ProcessPlatform.current.directory(pid)
  }
}

// Reads the agents' own records of their sessions and writes none of them. Each path takes a suppression of its own, so that a new one is a decision again.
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

  private fun claude(pid: Int): AgentSession? {
    val started = processes.startMillis(pid) ?: return null
    // The agent writes the record, so it is read as untrusted: only a regular file, never through a link, and checked on the descriptor it is read from.
    @Suppress("AgentSetup") val read = readUntrusted(home.resolve(".claude/sessions/$pid.json"), CLAUDE_RECORD_LIMIT) ?: return null
    if (read.cut) return null
    return claudeSession(read.text, pid, started)
  }

  private fun codex(group: Int): AgentSession? {
    val started = processes.startMillis(group) ?: return null
    val directory = processes.directory(group) ?: return null
    @Suppress("AgentSetup") val references = home.resolve(".codex/tui-thread-reference-capabilities")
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
    @Suppress("AgentSetup") val sessions = home.resolve(".codex/sessions")
    if (!Files.isDirectory(sessions)) return null
    val rollout = Files.find(sessions, CODEX_SESSIONS_DEPTH, { path, attributes -> attributes.isRegularFile && path.name.endsWith("-$id.jsonl") })
      .use { it.asSequence().firstOrNull() } ?: return null
    val directory = codexThreadDirectory(firstLine(rollout) ?: return null) ?: return null
    codexDirectories[id] = directory
    return directory
  }

  private fun firstLine(file: Path): String? = readUntrustedLine(file, FIRST_LINE_LIMIT)
}
