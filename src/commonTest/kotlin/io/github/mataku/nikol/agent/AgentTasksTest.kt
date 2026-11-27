package io.github.mataku.nikol.agent

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AgentTasksTest {
  // As Claude Code 2.1.332 wrote it after TaskCreate and TaskUpdate.
  private val written = """
    {
      "id": "2",
      "subject": "Probe round1 task B",
      "description": "Test task for transcript investigation",
      "status": "in_progress",
      "blocks": [],
      "blockedBy": []
    }
  """.trimIndent()

  @Test
  fun aWrittenTaskIsRead() {
    assertEquals(AgentTask(2, "Probe round1 task B", TaskStatus.IN_PROGRESS), claudeTask(written))
  }

  @Test
  fun everyStatusTaskUpdateSetsIsRead() {
    assertEquals(TaskStatus.PENDING, claudeTask(written.replace("in_progress", "pending"))?.status)
    assertEquals(TaskStatus.COMPLETED, claudeTask(written.replace("in_progress", "completed"))?.status)
  }

  @Test
  fun anUnknownStatusDropsTheTask() {
    assertNull(claudeTask(written.replace("in_progress", "deleted")))
  }

  @Test
  fun theActiveFormAndBlockersAreKept() {
    val task = claudeTask("""{"id":"3","subject":"Run tests","activeForm":"Running tests","status":"pending","blockedBy":["1","x","2"]}""")
    assertEquals(AgentTask(3, "Run tests", TaskStatus.PENDING, "Running tests", listOf(1, 2)), task)
  }

  @Test
  fun aTaskWithoutAnIdOrASubjectIsDropped() {
    assertNull(claudeTask("""{"subject":"Run tests","status":"pending"}"""))
    assertNull(claudeTask("""{"id":"a1","subject":"Run tests","status":"pending"}"""))
    assertNull(claudeTask("""{"id":"1","subject":" ","status":"pending"}"""))
    assertNull(claudeTask("""{"id":"1","subject":3,"status":"pending"}"""))
  }

  @Test
  fun textThatIsNotAnObjectIsDropped() {
    assertNull(claudeTask("[]"))
    assertNull(claudeTask("{"))
    assertNull(claudeTask(""))
  }

  @Test
  fun aTaskNestedTooDeeplyIsDroppedWithoutOverflowingTheStack() {
    val depth = 30_000
    val nested = """{"id":"1","subject":"A","status":"pending","metadata":""" + "[".repeat(depth) + "]".repeat(depth) + "}"
    assertNull(claudeTask(nested))
  }

  @Test
  fun theSubjectLosesInvisibleFormattingAndLineBreaks() {
    val task = claudeTask("""{"id":"1","subject":"Fix\u202e the\n\tbuild ","status":"pending"}""")
    assertEquals("Fix the build", task?.title)
  }

  @Test
  fun theSubjectLosesControlCharacters() {
    val task = claudeTask("""{"id":"1","subject":"Fix\u001b[31m the\u0000 build","activeForm":"\u0007Fixing","status":"pending"}""")
    assertEquals("Fix[31m the build", task?.title)
    assertEquals("Fixing", task?.activity)
  }

  @Test
  fun aLongSubjectIsCut() {
    assertEquals(200, claudeTask("""{"id":"1","subject":"${"a".repeat(300)}","status":"pending"}""")?.title?.length)
  }

  @Test
  fun aParentNamedInTheMetadataIsKept() {
    // As TaskCreate wrote it when given metadata {"parent": "5"}.
    val child = """{"id":"6","subject":"Probe child task","status":"pending","blocks":[],"blockedBy":[],"metadata":{"parent":"5"}}"""
    assertEquals(5L, claudeTask(child)?.parent)
    assertEquals(5L, claudeTask(child.replace("\"5\"", "5"))?.parent)
  }

  @Test
  fun aParentThatIsNotAnotherTaskIsIgnored() {
    assertNull(claudeTask("""{"id":"6","subject":"A","status":"pending","metadata":{"parent":"6"}}""")?.parent)
    assertNull(claudeTask("""{"id":"6","subject":"A","status":"pending","metadata":{"parent":"x"}}""")?.parent)
    assertNull(claudeTask("""{"id":"6","subject":"A","status":"pending","metadata":{"owner":"5"}}""")?.parent)
  }
}
