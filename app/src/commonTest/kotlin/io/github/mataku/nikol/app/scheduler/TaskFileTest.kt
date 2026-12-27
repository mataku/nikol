package io.github.mataku.nikol.app.scheduler

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TaskFileTest {
  @Test
  fun aMissingOrEmptyFileHasNoTasks() {
    assertEquals(TaskFile.EMPTY, TaskFile.parse(null))
    assertEquals(TaskFile.EMPTY, TaskFile.parse("  \n"))
  }

  @Test
  fun tasksAreReadWithTheirDefaults() {
    val file = TaskFile.parse(
      """
      { "tasks": [
        { "name": "review", "prompt": "Review\nthe PRs", "folder": "~/src", "schedule": { "at": "09:30", "days": ["mon", "fri"] } },
        { "name": "triage", "enabled": false, "prompt": "Triage", "folder": "/tmp", "agent": "codex", "schedule": { "every": 30 } }
      ] }
      """,
    )
    assertNull(file.failure)
    assertEquals(
      listOf(
        ScheduledTask("review", true, "Review\nthe PRs", "~/src", "claude", Schedule.Daily(9, 30, setOf(1, 5))),
        ScheduledTask("triage", false, "Triage", "/tmp", "codex", Schedule.Every(30)),
      ),
      file.tasks,
    )
  }

  @Test
  fun aFileThatIsNotATaskListFailsWhole() {
    assertTrue(TaskFile.parse("{").failure!!.contains("not valid JSON"))
    assertTrue(TaskFile.parse("""{ "tasks": 1 }""").failure!!.contains("tasks list"))
  }

  @Test
  fun eachBadTaskIsReportedAndTheRestKept() {
    val file = TaskFile.parse(
      """
      { "tasks": [
        { "name": "Bad Name", "prompt": "p", "folder": "~", "schedule": { "every": 15 } },
        { "name": "ok", "prompt": "p", "folder": "~", "schedule": { "every": 15 } },
        { "name": "ok", "prompt": "p", "folder": "~", "schedule": { "every": 15 } },
        { "name": "dash", "prompt": "-p", "folder": "~", "schedule": { "every": 15 } },
        { "name": "rel", "prompt": "p", "folder": "src", "schedule": { "every": 15 } },
        { "name": "hidden", "prompt": "p", "folder": "/src\napp", "schedule": { "every": 15 } },
        { "name": "sh", "prompt": "p", "folder": "~", "agent": "sh", "schedule": { "every": 15 } },
        { "name": "odd", "prompt": "p", "folder": "~", "schedule": { "every": 20 } },
        { "name": "late", "prompt": "p", "folder": "~", "schedule": { "at": "09:10" } },
        { "name": "both", "prompt": "p", "folder": "~", "schedule": { "every": 15, "at": "09:00" } },
        { "name": "nodays", "prompt": "p", "folder": "~", "schedule": { "at": "09:00", "days": [] } }
      ] }
      """,
    )
    assertEquals(listOf("ok"), file.tasks.map { it.name })
    assertEquals(
      listOf(
        "Bad Name: name must be 1 to 26 characters of a-z, 0-9, - and _",
        "ok: name is already used",
        "dash: prompt must not start with -",
        "rel: folder must start with / or ~/",
        "hidden: folder must be one line without hidden characters",
        "sh: agent must be claude or codex",
        "odd: every must be 15, 30 or 60",
        "late: at must be a time on the quarter hour, like 09:30",
        "both: schedule needs either every or at",
        "nodays: days must list some of mon, tue, wed, thu, fri, sat, sun",
      ),
      file.problems,
    )
  }

  @Test
  fun writingKeepsOtherKeysAndTheOrderOfTasks() {
    val file = TaskFile.parse(
      """{ "note": "mine", "tasks": [ { "name": "a", "prompt": "p", "folder": "~", "schedule": { "every": 15 }, "extra": 1 } ] }""",
    )
    val added = file.withTask(null, TaskForm(name = "b", prompt = "q", folder = " ~/x ", agent = "codex", every = 60))
    val toggled = TaskFile.parse(added.text()).withEnabled("a", false)
    val document = Json.parseToJsonElement(toggled.text()).jsonObject
    assertEquals("mine", document["note"]!!.jsonPrimitive.content)
    val tasks = document["tasks"]!!.jsonArray.map { it as JsonObject }
    assertEquals(listOf("a", "b"), tasks.map { it["name"]!!.jsonPrimitive.content })
    assertEquals("false", tasks[0]["enabled"]!!.jsonPrimitive.content)
    assertEquals("1", tasks[0]["extra"]!!.jsonPrimitive.content)
    assertEquals(listOf(ScheduledTask("b", true, "q", "~/x", "codex", Schedule.Every(60))), TaskFile.parse(toggled.text()).tasks.drop(1))
  }

  @Test
  fun aDailyFormWritesAllDaysAsNoDays() {
    val file = TaskFile.EMPTY.withTask(null, TaskForm(name = "d", prompt = "p", folder = "~", daily = true, hour = 7, minute = 45))
    val schedule = Json.parseToJsonElement(file.text()).jsonObject["tasks"]!!.jsonArray[0].jsonObject["schedule"]!!.jsonObject
    assertEquals(setOf("at"), schedule.keys)
    assertEquals("07:45", schedule["at"]!!.jsonPrimitive.content)
  }

  @Test
  fun editingReplacesTheTaskInPlaceAndRemovingDropsIt() {
    val file = TaskFile.EMPTY
      .withTask(null, TaskForm(name = "a", prompt = "p", folder = "~"))
      .withTask(null, TaskForm(name = "b", prompt = "p", folder = "~"))
      .withTask("a", TaskForm(name = "a", prompt = "changed", folder = "~"))
    assertEquals(listOf("a" to "changed", "b" to "p"), file.tasks.map { it.name to it.prompt })
    assertEquals(listOf("b"), file.withoutTask("a").tasks.map { it.name })
  }

  @Test
  fun aFormIsCheckedAgainstTheTasksBeforeIt() {
    val file = TaskFile.EMPTY.withTask(null, TaskForm(name = "a", prompt = "p", folder = "~"))
    assertEquals("name is already used", file.problemOf(null, TaskForm(name = "a", prompt = "p", folder = "~")))
    assertNull(file.problemOf("a", TaskForm(name = "a", prompt = "p", folder = "~")))
    assertEquals("prompt must not be empty", file.problemOf(null, TaskForm(name = "b", prompt = " ", folder = "~")))
    assertEquals("days must list some of mon, tue, wed, thu, fri, sat, sun", file.problemOf(null, TaskForm(name = "b", prompt = "p", folder = "~", daily = true, days = emptySet())))
  }

  @Test
  fun aFormComesBackFromItsTask() {
    val form = TaskForm(name = "d", prompt = "p", folder = "~", agent = "codex", daily = true, hour = 7, minute = 45, days = setOf(6, 7))
    val task = TaskFile.EMPTY.withTask(null, form).tasks.single()
    assertEquals(form, TaskForm.of(task))
  }
}
