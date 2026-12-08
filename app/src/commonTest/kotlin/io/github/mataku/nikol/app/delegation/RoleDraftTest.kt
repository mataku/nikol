package io.github.mataku.nikol.app.delegation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class RoleDraftTest {
  private val shown = RoleFields(agent = "codex", model = null, effort = "high", description = "Reviews")

  @Test
  fun onlyTheFieldsChangedInTheSheetAreAppliedToTheFileAsItIsNow() {
    val draft = RoleDraft.edit("review", shown).copy(fields = shown.copy(model = "gpt-5"))
    val now = RoleFields(agent = "claude", model = null, effort = "low", description = "Reviews code")
    assertEquals(RoleFields("claude", "gpt-5", "low", "Reviews code"), draft.change(now))
  }

  @Test
  fun clearingAFieldRemovesIt() {
    val draft = RoleDraft.edit("review", shown).copy(fields = shown.copy(effort = " "))
    assertEquals(null, draft.change(shown).effort)
  }

  @Test
  fun aNewRoleNeedsANameThatIsAWorkersAndNotTaken() {
    assertNotNull(RoleDraft.new().problem(taken = emptySet()))
    assertNotNull(RoleDraft.new().copy(name = "Review").problem(taken = emptySet()))
    assertNotNull(RoleDraft.new().copy(name = ORCHESTRATOR_ROLE).problem(taken = emptySet()))
    assertNotNull(RoleDraft.new().copy(name = "review").problem(taken = setOf("review")))
    assertNull(RoleDraft.new().copy(name = "review").problem(taken = emptySet()))
  }

  @Test
  fun theFieldsAreCheckedAsTheFileWouldBe() {
    assertNotNull(RoleDraft.edit("review", shown).copy(fields = shown.copy(model = "x\\")).problem(taken = emptySet()))
    assertNotNull(RoleDraft.edit("review", shown).copy(fields = shown.copy(description = "two\nlines")).problem(taken = emptySet()))
  }
}
