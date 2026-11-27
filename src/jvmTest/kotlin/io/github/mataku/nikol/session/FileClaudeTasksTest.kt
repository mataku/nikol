package io.github.mataku.nikol.session

import io.github.mataku.nikol.agent.AgentTask
import io.github.mataku.nikol.agent.TaskStatus
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class FileClaudeTasksTest {
  private val home: Path = Files.createTempDirectory("nikol-home")
  private val session = "00000000-0000-0000-0000-000000000000"
  private val tasks = FileClaudeTasks()

  @AfterTest
  fun cleanUp() {
    home.toFile().deleteRecursively()
  }

  private fun directory() = home.resolve(".claude/tasks/$session").createDirectories()

  private fun list(id: String = session) = home.resolve(".claude/tasks/$id").toString()

  // The list Claude Code 2.1.332 left after one finished plan and the start of a second, with the lock and counter files beside it.
  private fun writeProbedList() {
    val directory = directory()
    directory.resolve(".lock").writeText("")
    directory.resolve(".highwatermark").writeText("4")
    listOf(
      Triple("1", "Probe round1 task A", "completed"),
      Triple("2", "Probe round1 task B", "completed"),
      Triple("3", "Probe round2 task C", "pending"),
    ).forEach { (id, subject, status) ->
      directory.resolve("$id.json").writeText(
        """
        {
          "id": "$id",
          "subject": "$subject",
          "description": "Test task for transcript investigation",
          "status": "$status",
          "blocks": [],
          "blockedBy": []
        }
        """.trimIndent(),
      )
    }
  }

  @Test
  fun theTasksOfTheSessionAreReadInIdOrder() {
    writeProbedList()
    directory().resolve("10.json").writeText("""{"id":"10","subject":"Later","status":"pending"}""")
    assertEquals(
      listOf(
        AgentTask(1, "Probe round1 task A", TaskStatus.COMPLETED),
        AgentTask(2, "Probe round1 task B", TaskStatus.COMPLETED),
        AgentTask(3, "Probe round2 task C", TaskStatus.PENDING),
        AgentTask(10, "Later", TaskStatus.PENDING),
      ),
      tasks.read(list()),
    )
  }

  @Test
  fun aSessionWithoutAListHasNoTasks() {
    assertEquals(emptyList(), tasks.read(list()))
  }

  @Test
  fun aRelativeDirectoryIsNotRead() {
    assertEquals(emptyList(), tasks.read(".claude/tasks/$session"))
  }

  @Test
  fun filesThatAreNotTasksOfTheirNameAreSkipped() {
    val directory = directory()
    directory.resolve("1.json").writeText("""{"id":"2","subject":"Wrong file","status":"pending"}""")
    directory.resolve("2.json").writeText("{")
    directory.resolve("3.json").writeText(" ".repeat(70_000) + """{"id":"3","subject":"Big","status":"pending"}""")
    directory.resolve("4.json").createDirectories()
    directory.resolve("notes.json").writeText("""{"id":"5","subject":"Notes","status":"pending"}""")
    directory.resolve("6.json").writeText("""{"id":"6","subject":"Kept","status":"pending"}""")
    assertEquals(listOf(AgentTask(6, "Kept", TaskStatus.PENDING)), tasks.read(list()))
  }

  @Test
  fun aChangedFileIsReadAgain() {
    val file = directory().resolve("1.json")
    file.writeText("""{"id":"1","subject":"A","status":"pending"}""")
    assertEquals(TaskStatus.PENDING, tasks.read(list()).single().status)
    file.writeText("""{"id":"1","subject":"A","status":"completed"}""")
    Files.setLastModifiedTime(file, FileTime.fromMillis(Files.getLastModifiedTime(file).toMillis() + 1000))
    assertEquals(TaskStatus.COMPLETED, tasks.read(list()).single().status)
  }

  @Test
  fun anUnchangedFileIsNotParsedAgain() {
    val file = directory().resolve("1.json")
    file.writeText("""{"id":"1","subject":"A","status":"pending"}""")
    val modified = Files.getLastModifiedTime(file)
    tasks.read(list())
    // Same size and time: only a cached copy can still say "A".
    file.writeText("""{"id":"1","subject":"B","status":"pending"}""")
    Files.setLastModifiedTime(file, modified)
    assertEquals("A", tasks.read(list()).single().title)
  }

  @Test
  fun eachSessionKeepsItsOwnTasks() {
    val other = "00000000-0000-0000-0000-000000000001"
    directory().resolve("1.json").writeText("""{"id":"1","subject":"A","status":"pending"}""")
    home.resolve(".claude/tasks/$other").createDirectories().resolve("1.json").writeText("""{"id":"1","subject":"B","status":"pending"}""")
    assertEquals("A", tasks.read(list()).single().title)
    assertEquals("B", tasks.read(list(other)).single().title)
    assertEquals("A", tasks.read(list()).single().title)
  }

  @Test
  fun aLinkIsNotFollowed() {
    val outside = home.resolve("outside.json").apply { writeText("""{"id":"1","subject":"Elsewhere","status":"pending"}""") }
    Files.createSymbolicLink(directory().resolve("1.json"), outside)
    assertEquals(emptyList(), tasks.read(list()))
    val linkedSession = "00000000-0000-0000-0000-000000000002"
    Files.createSymbolicLink(home.resolve(".claude/tasks/$linkedSession"), directory())
    assertEquals(emptyList(), tasks.read(list(linkedSession)))
  }
}
