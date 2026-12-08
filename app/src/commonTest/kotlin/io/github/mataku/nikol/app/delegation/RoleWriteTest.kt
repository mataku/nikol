package io.github.mataku.nikol.app.delegation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class RoleWriteTest {
  private val fields = RoleFields(agent = "codex", model = "gpt-5", effort = null, description = "Reviews the change")

  @Test
  fun onlyTheKnownKeysChangeAndTheBodyAndOtherKeysStayAsTheyWere() {
    val text = "---\nagent: claude\ncolor: blue\neffort: high\n---\n\nReview it.\n  Keep this indent.\n"
    assertEquals(
      "---\nagent: codex\ncolor: blue\nmodel: gpt-5\ndescription: Reviews the change\n---\n\nReview it.\n  Keep this indent.\n",
      withFields(text, fields),
    )
  }

  @Test
  fun aFileWithoutFrontmatterGetsOneAboveItsText() {
    assertEquals("---\nagent: codex\nmodel: gpt-5\ndescription: Reviews the change\n---\nReview it.\n", withFields("Review it.\n", fields))
  }

  @Test
  fun aFileWithoutFrontmatterStaysAsItIsWhenEveryFieldIsEmpty() {
    assertEquals("Review it.\n", withFields("Review it.\n", RoleFields()))
  }

  @Test
  fun aFileWithWindowsLineEndsKeepsThem() {
    assertEquals("---\r\nagent: codex\r\n---\r\nReview.\r\n", withFields("---\r\nagent: claude\r\n---\r\nReview.\r\n", RoleFields(agent = "codex")))
    assertEquals("---\r\nagent: codex\r\n---\r\nReview.\r\n", withFields("Review.\r\n", RoleFields(agent = "codex")))
  }

  @Test
  fun aKeyGivenTwiceIsWrittenOnce() {
    assertEquals("---\nagent: codex\n---\n", withFields("---\nagent: a\nagent: b\n---\n", RoleFields(agent = "codex")))
  }

  @Test
  fun whatIsWrittenReadsBackTheSame() {
    val written = withFields("---\nx: y\n---\nBody", fields.copy(description = "\"Quoted\" on purpose\""))
    val role = parseRole("review", written)
    assertEquals(RoleFields("codex", "gpt-5", null, "\"Quoted\" on purpose\""), role.fields)
    assertEquals("Body", role.instructions)
  }

  @Test
  fun aDescriptionIsOneLineOfVisibleText() {
    assertNull(roleFieldsProblem(fields))
    assertNotNull(roleFieldsProblem(fields.copy(description = "two\nlines")))
    assertNotNull(roleFieldsProblem(fields.copy(description = "evil‮txt")))
    assertNotNull(roleFieldsProblem(fields.copy(description = "x".repeat(MAX_DESCRIPTION_LENGTH + 1))))
  }

  @Test
  fun aModelAnEffortAndAnAgentAreWhatALaunchCanPassOn() {
    assertNotNull(roleFieldsProblem(fields.copy(model = "x\\")))
    assertNotNull(roleFieldsProblem(fields.copy(effort = "high low")))
    assertNotNull(roleFieldsProblem(fields.copy(agent = "-p")))
  }
}
