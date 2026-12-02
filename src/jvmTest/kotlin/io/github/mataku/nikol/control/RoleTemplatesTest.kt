package io.github.mataku.nikol.control

import io.github.mataku.nikol.run.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.run.fields
import io.github.mataku.nikol.run.parseRole
import io.github.mataku.nikol.run.roleFieldsProblem
import java.nio.file.Files
import kotlin.io.path.exists
import kotlin.io.path.isSymbolicLink
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoleTemplatesTest {
  private val root = Files.createTempDirectory("nikol-templates")
  private val folder = root.resolve("role-templates")
  private val templates = RoleTemplates(folder)

  @AfterTest
  fun cleanUp() {
    root.toFile().deleteRecursively()
  }

  private fun role(set: String, name: String) = parseRole(name, RoleTemplates.bundled(set, name))

  @Test
  fun eachSetHasTheEntryAndSevenWorkers() {
    assertEquals(listOf("any-agent", "claude-and-codex"), RoleTemplates.SETS)
    assertEquals(listOf(ORCHESTRATOR_ROLE, "investigate", "architect", "implement", "bugfix", "perf", "refactor", "review"), RoleTemplates.NAMES)
  }

  @Test
  fun everyBundledTemplateIsARoleThatCanBeUsedAsItIs() {
    for (set in RoleTemplates.SETS) {
      for (name in RoleTemplates.NAMES) {
        val role = role(set, name)
        assertNull(roleFieldsProblem(role.fields), "$set/$name")
        assertNull(role.model, "$set/$name")
        assertNull(role.effort, "$set/$name")
        assertTrue(role.description.orEmpty().isNotBlank(), "$set/$name")
        assertTrue(role.instructions.isNotBlank(), "$set/$name")
      }
    }
  }

  @Test
  fun theAnyAgentSetRunsEveryWorkerOnTheEntrysAgent() {
    for (name in RoleTemplates.NAMES) assertNull(role("any-agent", name).agent, name)
  }

  @Test
  fun theClaudeAndCodexSetWorksOnClaudeCodeAndReviewsOnCodex() {
    for (name in RoleTemplates.NAMES - ORCHESTRATOR_ROLE - "review") assertEquals("claude", role("claude-and-codex", name).agent, name)
    assertEquals("codex", role("claude-and-codex", "review").agent)
  }

  @Test
  fun theEntryRunsOnClaudeCodeInBothSets() {
    for (set in RoleTemplates.SETS) assertNull(role(set, ORCHESTRATOR_ROLE).agent, set)
  }

  @Test
  fun theSetsDifferOnlyInTheWorkersAgents() {
    for (name in RoleTemplates.NAMES) {
      val anyAgent = RoleTemplates.bundled("any-agent", name)
      val agent = role("claude-and-codex", name).agent
      val expected = if (agent == null) anyAgent else anyAgent.replaceFirst("---\n", "---\nagent: $agent\n")
      assertEquals(expected, RoleTemplates.bundled("claude-and-codex", name), name)
    }
  }

  @Test
  fun showingWritesEachSetToItsOwnFolderOverWhatIsThere() {
    Files.createDirectories(folder.resolve("any-agent"))
    folder.resolve("any-agent/review.md").writeText("old")
    assertTrue(templates.write())
    for (set in RoleTemplates.SETS) {
      for (name in RoleTemplates.NAMES) assertEquals(RoleTemplates.bundled(set, name), folder.resolve("$set/$name.md").readText())
    }
  }

  @Test
  fun showingRemovesTheSingleSetAnOlderNikolWrote() {
    Files.createDirectories(folder)
    for (name in listOf(ORCHESTRATOR_ROLE, "implement", "review")) folder.resolve("$name.md").writeText("old")
    folder.resolve("notes.md").writeText("mine")
    assertTrue(templates.write())
    for (name in listOf(ORCHESTRATOR_ROLE, "implement", "review")) assertFalse(folder.resolve("$name.md").exists(), name)
    assertEquals("mine", folder.resolve("notes.md").readText())
  }

  @Test
  fun anOldTemplateThatIsALinkIsRemovedWithoutTouchingItsTarget() {
    Files.createDirectories(folder)
    val outside = root.resolve("mine.md").also { it.writeText("mine") }
    Files.createSymbolicLink(folder.resolve("review.md"), outside)
    assertTrue(templates.write())
    assertFalse(Files.exists(folder.resolve("review.md"), java.nio.file.LinkOption.NOFOLLOW_LINKS))
    assertEquals("mine", outside.readText())
  }

  @Test
  fun aFolderThatIsALinkIsNotWrittenInto() {
    val roles = Files.createDirectories(root.resolve("roles"))
    Files.createSymbolicLink(folder, roles)
    assertFalse(templates.write())
    assertFalse(Files.exists(roles.resolve("any-agent")))
  }

  @Test
  fun aSetFolderThatIsALinkIsNotWrittenInto() {
    val roles = Files.createDirectories(root.resolve("roles"))
    Files.createDirectories(folder)
    Files.createSymbolicLink(folder.resolve("any-agent"), roles)
    assertFalse(templates.write())
    assertFalse(Files.exists(roles.resolve("orchestrator.md")))
  }

  @Test
  fun aLinkInASetFolderIsReplacedRatherThanFollowed() {
    Files.createDirectories(folder.resolve("any-agent"))
    val outside = root.resolve("mine.md").also { it.writeText("mine") }
    Files.createSymbolicLink(folder.resolve("any-agent/review.md"), outside)
    assertTrue(templates.write())
    assertFalse(folder.resolve("any-agent/review.md").isSymbolicLink())
    assertEquals("mine", outside.readText())
  }
}
