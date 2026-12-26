package io.github.mataku.nikol.app.delegation

import io.github.mataku.nikol.lens.core.visibleText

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

// Apart from the orchestrator's, since a project goes on for days and keeps notes; without the file a project follows orchestrator.md.
const val PROJECT_ROLE = "project"

fun isWorkerRoleName(name: String): Boolean = isRoleName(name) && name != ORCHESTRATOR_ROLE && name != PROJECT_ROLE

// A file's name holds at most 255 bytes, ".md" included, so a longer name names no role; kept and saved names are held to it, since each goes to every lens on every change of state.
const val MAX_ROLE_NAME_LENGTH = 252

fun isSavedRoleName(name: String): Boolean = name.length <= MAX_ROLE_NAME_LENGTH && isWorkerRoleName(name)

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

/** What the settings change in a role's frontmatter; null leaves a key out. */
data class RoleFields(val agent: String? = null, val model: String? = null, val effort: String? = null, val description: String? = null)

val Role.fields: RoleFields get() = RoleFields(agent, model, effort, description)

const val MAX_DESCRIPTION_LENGTH = 200

private val FIELD_KEYS = listOf("agent", "model", "effort", "description")

/** Null when [fields] can be written, or else what is wrong, for the settings. */
fun roleFieldsProblem(fields: RoleFields): String? {
  fields.agent?.let { if (!isChoiceValue(it)) return "an agent is a name from the agents setting" }
  fields.model?.let { if (!isChoiceValue(it)) return "a model is letters, digits and . _ : / [ ] -" }
  fields.effort?.let { if (!isChoiceValue(it)) return "an effort is letters, digits and . _ : / [ ] -" }
  // One visible line, so that a description cannot end the frontmatter or add a key, and reads the same in nikol agent roles.
  fields.description?.let {
    if (it.length > MAX_DESCRIPTION_LENGTH) return "a description is at most $MAX_DESCRIPTION_LENGTH characters"
    if (it.any { char -> char < ' ' || char == '\u007F' } || visibleText(it) != it) return "a description is one line of visible text"
  }
  return null
}

// The text is read again just before this, since the body may have been edited in another app since the settings showed it.
fun withFields(text: String, fields: RoleFields): String {
  val values = mapOf("agent" to fields.agent, "model" to fields.model, "effort" to fields.effort, "description" to fields.description)
    .mapValues { (_, value) -> value?.trim()?.ifEmpty { null } }
  val lines = text.lines()
  val newline = if ("\r\n" in text) "\r\n" else "\n"
  val close = if (lines.firstOrNull()?.trim() == "---") lines.drop(1).indexOfFirst { it.trim() == "---" } else -1
  if (close < 0 && values.values.all { it == null }) return text
  val front = if (close < 0) emptyList() else lines.subList(1, close + 1)
  val body = if (close < 0) text else lines.drop(close + 2).joinToString(newline)
  val written = HashSet<String>()
  val kept = front.mapNotNull { line ->
    val key = line.substringBefore(':', "").trim()
    when {
      key !in FIELD_KEYS -> line
      key in written -> null
      else -> {
        written += key
        values[key]?.let { "$key: ${quoted(it)}" }
      }
    }
  }
  val added = FIELD_KEYS.filter { it !in written }.mapNotNull { key -> values[key]?.let { "$key: ${quoted(it)}" } }
  val all = kept + added
  return "---$newline" + (if (all.isEmpty()) "" else all.joinToString(newline) + newline) + "---$newline" + body
}

// parseRole takes off one pair of matching quotes, so a value that is itself quoted gets the other kind around it to come back whole.
private fun quoted(value: String): String = when {
  value.length >= 2 && value.first() == '"' && value.last() == '"' -> "'$value'"
  value.length >= 2 && value.first() == '\'' && value.last() == '\'' -> "\"$value\""
  else -> value
}
