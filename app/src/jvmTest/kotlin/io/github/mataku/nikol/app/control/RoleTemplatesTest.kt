package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.app.delegation.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.app.delegation.PROJECT_ROLE
import io.github.mataku.nikol.app.delegation.fields
import io.github.mataku.nikol.app.delegation.parseRole
import io.github.mataku.nikol.app.delegation.roleFieldsProblem
import java.io.File
import java.nio.file.Files
import kotlin.io.path.deleteRecursively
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
    root.deleteRecursively()
  }

  private fun role(set: String, name: String) = parseRole(name, RoleTemplates.bundled(set, name))

  @Test
  fun theSetsAndNamesCoverEveryBundledTemplate() {
    val folder = File("app/src/jvmMain/resources/role-templates")
    val bundled = folder.listFiles()!!.filter { it.isDirectory }
      .associate { set -> set.name to set.list()!!.filter { it.endsWith(".md") }.map { it.removeSuffix(".md") }.toSet() }
    assertEquals(RoleTemplates.SETS.associateWith { RoleTemplates.NAMES.toSet() }, bundled)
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
    for (name in RoleTemplates.NAMES - ORCHESTRATOR_ROLE - PROJECT_ROLE - "review") assertEquals("claude", role("claude-and-codex", name).agent, name)
    assertEquals("codex", role("claude-and-codex", "review").agent)
  }

  @Test
  fun theEntryAndAProjectsOrchestratorRunOnClaudeCodeInBothSets() {
    for (set in RoleTemplates.SETS) {
      for (name in listOf(ORCHESTRATOR_ROLE, PROJECT_ROLE)) assertNull(role(set, name).agent, "$set/$name")
    }
  }

  // project.md is read instead of orchestrator.md, not after it, so a rule on handing work out that only one of them has is missing from the other.
  @Test
  fun aProjectsOrchestratorHandsWorkOutByTheEntrysRules() {
    fun rules(name: String) = role("any-agent", name).instructions.lines().filter { it.startsWith("- ") && !it.startsWith("- review:") }
    assertEquals(emptyList(), rules(ORCHESTRATOR_ROLE) - rules(PROJECT_ROLE).toSet())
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

  private val roles = root.resolve("roles")
  private val files = RoleFiles(roles)

  @Test
  fun everySetHasAOneLineSummary() {
    for (set in RoleTemplates.SETS) {
      val summary = RoleTemplates.summary(set)
      assertTrue(summary.isNotBlank() && '\n' !in summary, set)
    }
  }

  @Test
  fun copyingASetIntoAnEmptyFolderAddsEveryFileAsBundled() {
    val copy = RoleTemplates.copySet("claude-and-codex", files)
    assertEquals(SetCopy(RoleTemplates.NAMES, emptyList(), null), copy)
    for (name in RoleTemplates.NAMES) assertEquals(RoleTemplates.bundled("claude-and-codex", name), roles.resolve("$name.md").readText())
  }

  @Test
  fun copyingASetKeepsEveryFileAlreadyThereAndNamesIt() {
    Files.createDirectories(roles)
    roles.resolve("implement.md").writeText("mine")
    Files.createSymbolicLink(roles.resolve("review.md"), root.resolve("gone.md"))
    val copy = RoleTemplates.copySet("any-agent", files)
    assertEquals(listOf("implement", "review"), copy.kept)
    assertEquals(RoleTemplates.NAMES - "implement" - "review", copy.added)
    assertNull(copy.problem)
    assertEquals("mine", roles.resolve("implement.md").readText())
    assertTrue(roles.resolve("review.md").isSymbolicLink())
    assertFalse(root.resolve("gone.md").exists())
  }

  @Test
  fun aRolesFolderThatIsALinkIsWrittenThrough() {
    val dotfiles = Files.createDirectories(root.resolve("dotfiles"))
    Files.createSymbolicLink(roles, dotfiles)
    assertNull(RoleTemplates.copySet("any-agent", files).problem)
    assertTrue(roles.isSymbolicLink())
    assertEquals(RoleTemplates.bundled("any-agent", "review"), dotfiles.resolve("review.md").readText())
  }

  @Test
  fun aRolesFolderThatCannotBeMadeGivesAProblem() {
    root.resolve("roles").writeText("a file, not a folder")
    val copy = RoleTemplates.copySet("any-agent", files)
    assertEquals(emptyList(), copy.added)
    assertTrue(copy.problem != null)
  }

  @Test
  fun aRolesFolderThatIsALinkToNothingSaysSoRatherThanThatAFileExists() {
    Files.createSymbolicLink(roles, root.resolve("gone"))
    val copy = RoleTemplates.copySet("any-agent", files)
    assertEquals(emptyList(), copy.added + copy.kept)
    assertTrue(copy.problem!!.startsWith("the roles folder cannot be made"), copy.problem)
  }

  @Test
  fun theSetsFilesSayWhichAreAlreadyThereAndWhichOfThoseAreEmpty() {
    Files.createDirectories(roles)
    roles.resolve("orchestrator.md").writeText("")
    roles.resolve("review.md").writeText("---\ndescription: mine\n---\nReview.")
    val shown = RoleTemplates.files("any-agent", files).associateBy { it.name }
    assertEquals(RoleTemplates.NAMES, RoleTemplates.files("any-agent", files).map { it.name })
    assertEquals(Presence.EMPTY, shown.getValue("orchestrator").presence)
    assertEquals(Presence.PRESENT, shown.getValue("review").presence)
    assertEquals(Presence.MISSING, shown.getValue("implement").presence)
    assertEquals(role("any-agent", "implement").description, shown.getValue("implement").description)
  }
}
