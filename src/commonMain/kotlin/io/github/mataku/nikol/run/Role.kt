package io.github.mataku.nikol.run

data class Role(
  val name: String,
  val agent: String?,
  val model: String?,
  val effort: String?,
  val description: String?,
  val instructions: String,
)

const val ROLE_EXTENSION = ".md"

// The entry's own role, kept with the workers' so that every "how the agent should behave" is in one folder.
// It is never listed or started as a worker: a worker with the entry's instructions would hand work out again.
const val ORCHESTRATOR_ROLE = "orchestrator"

fun isWorkerRoleName(name: String): Boolean = isRoleName(name) && name != ORCHESTRATOR_ROLE

// The instructions and the task together must stay under the 1 MiB that macOS passes to a program as arguments.
const val MAX_ROLE_BYTES = 256 * 1024

private val ROLE_NAME = Regex("[a-z0-9][a-z0-9-]*")

// The name comes from an agent's --role, so it is checked before it becomes a file name: "../x" would reach any .md file.
fun isRoleName(name: String): Boolean = ROLE_NAME.matches(name)

// Only "key: value" lines, rather than YAML through a library: a role needs four plain values.
fun parseRole(name: String, text: String): Role {
  val lines = text.lines()
  val close = if (lines.firstOrNull()?.trim() == "---") lines.drop(1).indexOfFirst { it.trim() == "---" } else -1
  if (close < 0) return Role(name, null, null, null, null, text.trim())
  val fields = lines.subList(1, close + 1).mapNotNull { line ->
    val colon = line.indexOf(':')
    if (colon <= 0) null else line.substring(0, colon).trim() to unquoted(line.substring(colon + 1).trim())
  }.filter { it.second.isNotEmpty() }.toMap()
  val instructions = lines.drop(close + 2).joinToString("\n").trim()
  return Role(name, fields["agent"], fields["model"], fields["effort"], fields["description"], instructions)
}

private fun unquoted(value: String): String =
  if (value.length >= 2 && (value.first() == '"' || value.first() == '\'') && value.last() == value.first()) value.substring(1, value.length - 1) else value
