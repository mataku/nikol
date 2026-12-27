package io.github.mataku.nikol.app.scheduler

import io.github.mataku.nikol.app.project.isRepositoryPath
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

const val TASK_FILE_NAME = "scheduled-tasks.json"
val AGENTS: List<String> = listOf("claude", "codex")

private val NAME = Regex("^[a-z0-9_-]{1,26}$")
private val AT = Regex("^([01]\\d|2[0-3]):(00|15|30|45)$")
private val DAY_NAMES = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
private val pretty = Json { prettyPrint = true }

data class ScheduledTask(val name: String, val enabled: Boolean, val prompt: String, val folder: String, val agent: String, val schedule: Schedule)

data class TaskForm(
  val name: String = "",
  val prompt: String = "",
  val folder: String = "",
  val agent: String = "claude",
  val daily: Boolean = false,
  val every: Int = 30,
  val hour: Int = 9,
  val minute: Int = 0,
  val days: Set<Int> = ALL_DAYS,
) {
  fun entry(base: JsonObject?): JsonObject {
    val schedule = if (daily) {
      val at = JsonPrimitive("${twoDigits(hour)}:${twoDigits(minute)}")
      if (days == ALL_DAYS) mapOf("at" to at) else mapOf("at" to at, "days" to JsonArray(days.sorted().map { JsonPrimitive(DAY_NAMES[it - 1]) }))
    } else {
      mapOf("every" to JsonPrimitive(every))
    }
    val fields = mapOf(
      "name" to JsonPrimitive(name),
      "enabled" to (base?.get("enabled") ?: JsonPrimitive(true)),
      "prompt" to JsonPrimitive(prompt),
      "folder" to JsonPrimitive(folder.trim()),
      "agent" to JsonPrimitive(agent),
      "schedule" to JsonObject(schedule),
    )
    return JsonObject((base ?: emptyMap()) + fields)
  }

  companion object {
    fun of(task: ScheduledTask): TaskForm {
      val base = TaskForm(name = task.name, prompt = task.prompt, folder = task.folder, agent = task.agent)
      return when (val schedule = task.schedule) {
        is Schedule.Every -> base.copy(every = schedule.minutes)
        is Schedule.Daily -> base.copy(daily = true, hour = schedule.hour, minute = schedule.minute, days = schedule.days)
      }
    }
  }
}

// entries holds every task as written, not only the valid ones: a write from the valid ones alone would drop those Nikol cannot read.
data class TaskFile(
  val document: JsonObject,
  val entries: List<JsonElement>,
  val tasks: List<ScheduledTask>,
  val problems: List<String>,
  val failure: String?,
) {
  fun text(): String = pretty.encodeToString(JsonObject.serializer(), JsonObject(document + ("tasks" to JsonArray(entries)))) + "\n"

  fun problemOf(base: String?, form: TaskForm): String? {
    val before = if (base == null) entries else entries.take(indexOf(base).coerceAtLeast(0))
    return problemOf(form.entry(null), before.mapNotNull { nameOf(it) }.toSet())
  }

  fun withTask(base: String?, form: TaskForm): TaskFile {
    val at = base?.let(::indexOf) ?: -1
    val next = if (at < 0) entries + form.entry(null) else entries.mapIndexed { index, kept -> if (index == at) form.entry(kept as? JsonObject) else kept }
    return from(document, next)
  }

  fun withEnabled(name: String, enabled: Boolean): TaskFile =
    from(document, entries.map { entry -> if (nameOf(entry) == name && entry is JsonObject) JsonObject(entry + ("enabled" to JsonPrimitive(enabled))) else entry })

  fun withoutTask(name: String): TaskFile {
    val at = indexOf(name)
    return if (at < 0) this else from(document, entries.filterIndexed { index, _ -> index != at })
  }

  private fun indexOf(name: String): Int = entries.indexOfFirst { nameOf(it) == name }

  companion object {
    val EMPTY = TaskFile(JsonObject(emptyMap()), emptyList(), emptyList(), emptyList(), null)

    fun parse(text: String?): TaskFile {
      if (text == null || text.isBlank()) return EMPTY
      val document = try {
        Json.parseToJsonElement(text)
      } catch (_: SerializationException) {
        return EMPTY.copy(failure = "$TASK_FILE_NAME is not valid JSON")
      }
      val tasks = (document as? JsonObject)?.get("tasks") as? JsonArray
        ?: return EMPTY.copy(document = document as? JsonObject ?: JsonObject(emptyMap()), failure = "$TASK_FILE_NAME must be an object with a tasks list")
      return from(document, tasks)
    }

    private fun from(document: JsonObject, entries: List<JsonElement>): TaskFile {
      val taken = mutableSetOf<String>()
      val tasks = mutableListOf<ScheduledTask>()
      val problems = mutableListOf<String>()
      entries.forEachIndexed { index, entry ->
        val name = nameOf(entry)
        val problem = problemOf(entry, taken)
        if (problem == null) tasks += taskOf(entry as JsonObject) else problems += "${name ?: "#${index + 1}"}: $problem"
        if (name != null) taken += name
      }
      return TaskFile(document, entries, tasks, problems, null)
    }
  }
}

private fun nameOf(entry: JsonElement): String? = ((entry as? JsonObject)?.get("name") as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun problemOf(entry: JsonElement, taken: Set<String>): String? {
  if (entry !is JsonObject) return "a task must be an object"
  val name = entry.text("name")
  val prompt = entry.text("prompt")
  val folder = entry.text("folder")
  return when {
    name == null || !NAME.matches(name) -> "name must be 1 to 26 characters of a-z, 0-9, - and _"
    name in taken -> "name is already used"
    entry["enabled"] != null && (entry["enabled"] as? JsonPrimitive)?.booleanOrNull == null -> "enabled must be true or false"
    prompt == null || prompt.isBlank() -> "prompt must not be empty"
    prompt.startsWith("-") -> "prompt must not start with -"
    folder == null || !(folder == "~" || folder.startsWith("/") || folder.startsWith("~/")) -> "folder must start with / or ~/"
    !isRepositoryPath(folder) -> "folder must be one line without hidden characters"
    entry["agent"] != null && entry.text("agent") !in AGENTS -> "agent must be claude or codex"
    else -> scheduleProblem(entry["schedule"])
  }
}

private fun scheduleProblem(schedule: JsonElement?): String? {
  if (schedule !is JsonObject || ("every" in schedule) == ("at" in schedule)) return "schedule needs either every or at"
  if ("every" in schedule) return if ((schedule["every"] as? JsonPrimitive)?.intOrNull in INTERVALS) null else "every must be 15, 30 or 60"
  if (schedule.text("at")?.let(AT::matches) != true) return "at must be a time on the quarter hour, like 09:30"
  val days = schedule["days"] ?: return null
  val names = (days as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.content }
  val valid = names != null && names.isNotEmpty() && names.all { it in DAY_NAMES } && names.toSet().size == names.size
  return if (valid) null else "days must list some of mon, tue, wed, thu, fri, sat, sun"
}

private fun taskOf(entry: JsonObject): ScheduledTask {
  val schedule = entry["schedule"] as JsonObject
  val every = (schedule["every"] as? JsonPrimitive)?.intOrNull
  return ScheduledTask(
    name = entry.text("name")!!,
    enabled = (entry["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true,
    prompt = entry.text("prompt")!!,
    folder = entry.text("folder")!!,
    agent = entry.text("agent") ?: "claude",
    schedule = if (every != null) {
      Schedule.Every(every)
    } else {
      val (hour, minute) = schedule.text("at")!!.split(":").map(String::toInt)
      val days = (schedule["days"] as? JsonArray)?.map { DAY_NAMES.indexOf((it as JsonPrimitive).content) + 1 }?.toSet() ?: ALL_DAYS
      Schedule.Daily(hour, minute, days)
    },
  )
}

private fun twoDigits(value: Int): String = value.toString().padStart(2, '0')
