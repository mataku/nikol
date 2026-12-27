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
// Short, since a thread without a known directory is left out when the tab's thread is chosen, and another thread of the same folder could be taken for it meanwhile.
private const val CODEX_MISSING_NANOS = 2_000_000_000L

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
  private val nanoTime: () -> Long = java.lang.System::nanoTime,
) : AgentSessions {
  private val codexDirectories = ConcurrentHashMap<String, String>()

  // When a thread's rollout was last looked for and not found.
  private val codexMissing = ConcurrentHashMap<String, Long>()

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
  // A rollout not found is looked for again only after a while, since it may yet be written: a session is asked for with every status report of a tab, and each would otherwise walk the folder again for every thread without one.
  private fun codexDirectory(id: String): String? {
    codexDirectories[id]?.let { return it }
    val now = nanoTime()
    codexMissing[id]?.let { if (now - it < CODEX_MISSING_NANOS) return null }
    val directory = findCodexDirectory(id)
    if (directory == null) {
      codexMissing.values.removeIf { now - it >= CODEX_MISSING_NANOS }
      codexMissing[id] = now
      return null
    }
    codexMissing.remove(id)
    codexDirectories[id] = directory
    return directory
  }

  private fun findCodexDirectory(id: String): String? {
    @Suppress("AgentSetup") val sessions = home.resolve(".codex/sessions")
    if (!Files.isDirectory(sessions)) return null
    val rollout = Files.find(sessions, CODEX_SESSIONS_DEPTH, { path, attributes -> attributes.isRegularFile && path.name.endsWith("-$id.jsonl") })
      .use { it.asSequence().firstOrNull() } ?: return null
    return codexThreadDirectory(firstLine(rollout) ?: return null)
  }

  private fun firstLine(file: Path): String? = readUntrustedLine(file, FIRST_LINE_LIMIT)
}
