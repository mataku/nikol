package io.github.mataku.nikol.agent

import io.github.mataku.nikol.terminal.visibleText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

enum class TaskStatus { PENDING, IN_PROGRESS, COMPLETED }

data class AgentTask(
  val id: Long,
  val title: String,
  val status: TaskStatus,
  val activity: String? = null,
  val blockedBy: List<Long> = emptyList(),
  val parent: Long? = null,
)

const val MAX_TASKS = 200
private const val MAX_TITLE = 200

private val TASK_ID = Regex("[0-9]{1,9}")

fun isTaskId(text: String): Boolean = TASK_ID.matches(text)

/**
 * Reads one file of Claude Code's task list, `~/.claude/tasks/<session id>/<task id>.json`, as `TaskCreate` and `TaskUpdate` write it.
 * Claude Code has no subtasks, so a subtask is a task whose `metadata` names its parent's id under `parent`.
 */
fun claudeTask(text: String): AgentTask? {
  val root = try {
    Json.parseToJsonElement(text) as? JsonObject
  } catch (_: IllegalArgumentException) {
    null
  } ?: return null
  val id = root.string("id")?.takeIf(::isTaskId)?.toLong() ?: return null
  val title = root.string("subject")?.let(::shown) ?: return null
  val status = when (root.string("status")) {
    "pending" -> TaskStatus.PENDING
    "in_progress" -> TaskStatus.IN_PROGRESS
    "completed" -> TaskStatus.COMPLETED
    else -> return null
  }
  val blockedBy = (root["blockedBy"] as? JsonArray).orEmpty()
    .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(::isTaskId)?.toLong() }
  // The agent may give the id as a number or as the string the files use.
  val parent = ((root["metadata"] as? JsonObject)?.get("parent") as? JsonPrimitive)?.contentOrNull
    ?.takeIf(::isTaskId)?.toLong()?.takeIf { it != id }
  return AgentTask(id, title, status, root.string("activeForm")?.let(::shown), blockedBy, parent)
}

// Text from the agent is shown outside the terminal, so it loses invisible formatting, line breaks and other control characters.
private fun shown(text: String): String? =
  visibleText(text).replace(Regex("\\s+"), " ").filterNot(Char::isISOControl).trim().take(MAX_TITLE).ifEmpty { null }

private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
