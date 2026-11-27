package io.github.mataku.nikol.persist

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** [tasks] is the directory of a Claude Code session's task list, when it is known. */
data class AgentSession(val directory: String?, val id: String?, val tasks: String? = null)

fun interface AgentSessions {
  fun find(app: AgentApp, group: Int): AgentSession?

  companion object {
    val NONE = AgentSessions { _, _ -> null }
  }
}

fun claudeSession(text: String, pid: Int, startedMillis: Long): AgentSession? {
  val root = parsed(text) ?: return null
  if (root.int("pid") != pid || root.string("kind") != "interactive") return null
  // A record from before the process started was left by an earlier process with the same pid.
  val startedAt = root.long("startedAt") ?: return null
  if (startedAt < startedMillis) return null
  return AgentSession(root.string("cwd"), root.string("sessionId")?.takeIf(::isSessionId))
}

fun codexThreadDirectory(firstLine: String): String? {
  val root = parsed(firstLine) ?: return null
  if (root.string("type") != "session_meta") return null
  return (root["payload"] as? JsonObject)?.string("cwd")
}

data class CodexThread(val id: String, val touchedMillis: Long, val directory: String?)

// Codex links no thread to the TUI process, so the thread is guessed, and left unknown rather than guessed wrong when more than one could be it.
fun codexThread(threads: List<CodexThread>, startedMillis: Long, directory: String): String? =
  threads.filter { it.touchedMillis >= startedMillis && it.directory == directory }.singleOrNull()?.id

private fun parsed(text: String): JsonObject? = try {
  Json.parseToJsonElement(text) as? JsonObject
} catch (_: IllegalArgumentException) {
  null
}

private fun JsonObject.string(key: String): String? = runCatching { get(key)?.jsonPrimitive?.contentOrNull }.getOrNull()

private fun JsonObject.int(key: String): Int? = runCatching { get(key)?.jsonPrimitive?.intOrNull }.getOrNull()

private fun JsonObject.long(key: String): Long? = runCatching { get(key)?.jsonPrimitive?.longOrNull }.getOrNull()
