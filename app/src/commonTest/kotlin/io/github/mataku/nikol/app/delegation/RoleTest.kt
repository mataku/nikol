package io.github.mataku.nikol.app.delegation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoleTest {
  @Test
  fun theFrontmatterGivesTheAgentModelEffortAndDescriptionAndTheRestIsTheInstructions() {
    val role = parseRole(
      "implement",
      "---\nagent: claude\nmodel: sonnet\neffort: high\ndescription: Writes the code\n---\nImplement it.\nRun the tests.\n",
    )
    assertEquals(Role("implement", "claude", "sonnet", "high", "Writes the code", "Implement it.\nRun the tests."), role)
  }

  @Test
  fun everyFieldOfTheFrontmatterMayBeLeftOut() {
    assertEquals(Role("review", null, null, null, null, "Review the branch."), parseRole("review", "---\n---\nReview the branch."))
  }

  @Test
  fun aFileWithoutFrontmatterIsAllInstructions() {
    assertEquals(Role("review", null, null, null, null, "Review the branch."), parseRole("review", "Review the branch.\n"))
  }

  @Test
  fun quotesAroundAValueAreTakenOffAndUnknownKeysAreIgnored() {
    val role = parseRole("design", "---\nmodel: \"fable[1m]\"\ncolor: blue\ndescription: 'Designs: before coding'\n---\nx")
    assertEquals("fable[1m]", role.model)
    assertEquals("Designs: before coding", role.description)
  }

  @Test
  fun anEmptyValueIsLeftOut() {
    assertNull(parseRole("x", "---\nmodel:\neffort:   \n---\ny").model)
  }

  @Test
  fun aFrontmatterThatIsNeverClosedIsAllInstructions() {
    assertEquals("---\nagent: claude\nDo it.", parseRole("x", "---\nagent: claude\nDo it.").instructions)
  }

  @Test
  fun roleNamesAreLowercaseLettersDigitsAndHyphens() {
    assertTrue(isRoleName("implement"))
    assertTrue(isRoleName("review-2"))
    assertFalse(isRoleName("../secret"))
    assertFalse(isRoleName("Review"))
    assertFalse(isRoleName("-x"))
    assertFalse(isRoleName(""))
  }
}
