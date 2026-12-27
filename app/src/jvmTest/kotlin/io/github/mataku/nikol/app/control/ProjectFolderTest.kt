package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.app.project.Project
import io.github.mataku.nikol.app.project.ProjectId
import io.github.mataku.nikol.app.state.ProjectRole
import java.nio.file.Files
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.isDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ProjectFolderTest {
  private val root = Files.createTempDirectory("nikol-projects")
  private val roles = root.resolve("roles").createDirectories()
  private val projects = root.resolve("projects")
  private val folder = ProjectFolder(RoleFiles(roles), projects, "/Users/me")
  private val project = Project(ProjectId("a".repeat(32)), "Ruby 4.1", "", "", listOf("/src/app"))
  private val own = projects.resolve(project.id.value)

  @AfterTest
  fun cleanUp() {
    root.deleteRecursively()
  }

  @Test
  fun aSavedProjectIsReadBackAndHasAStateFolder() {
    assertTrue(folder.save(project))
    assertEquals(listOf(project), folder.load())
    assertTrue(own.resolve("state").isDirectory())
  }

  @Test
  fun savingAgainKeepsTheState() {
    folder.save(project)
    own.resolve("state/now.md").writeText("gem X is in review")
    assertTrue(folder.save(project.copy(title = "Ruby 4.2")))
    assertEquals("gem X is in review", own.resolve("state/now.md").readText())
    assertEquals("Ruby 4.2", folder.load().single().title)
  }

  @Test
  fun projectsAreListedByTitle() {
    folder.save(project)
    folder.save(Project(ProjectId("b".repeat(32)), "auth", "", "", listOf("/src/app")))
    assertEquals(listOf("auth", "Ruby 4.1"), folder.load().map { it.title })
  }

  @Test
  fun whatIsNoProjectIsLeftOutAndKept() {
    folder.save(project)
    projects.resolve("notes").createDirectories().resolve("project.json").writeText(own.resolve("project.json").readText())
    projects.resolve("c".repeat(32)).createDirectories().resolve("project.json").writeText("{")
    projects.resolve("d".repeat(32)).createDirectories().resolve("project.json").writeText(" ".repeat(MAX_PROJECT_BYTES + 1))
    assertEquals(listOf(project), folder.load())
    assertEquals("{", projects.resolve("c".repeat(32)).resolve("project.json").readText())
  }

  @Test
  fun aLinkInPlaceOfAProjectIsNotRead() {
    folder.save(project)
    val linked = projects.resolve("e".repeat(32)).createDirectories()
    Files.createSymbolicLink(linked.resolve("project.json"), own.resolve("project.json"))
    Files.createSymbolicLink(projects.resolve("f".repeat(32)), own)
    assertEquals(listOf(project), folder.load())
  }

  @Test
  fun launchFilesAreNotWrittenThroughALinkedFolder() {
    folder.save(project)
    assertTrue(folder.writeLaunch(project.id, mapOf("start.sh" to "#!/bin/sh")))
    assertEquals("#!/bin/sh", own.resolve("launch/start.sh").readText())
    own.resolve("launch").deleteRecursively()
    val outside = root.resolve("outside").createDirectories()
    Files.createSymbolicLink(own.resolve("launch"), outside)
    assertFalse(folder.writeLaunch(project.id, mapOf("start.sh" to "#!/bin/sh")))
    assertFalse(Files.exists(outside.resolve("start.sh")))
  }

  @Test
  fun aProjectFollowsItsOwnRoleAndWithoutOneTheOrchestrators() {
    assertEquals(ProjectRole.Found(null), folder.role())
    roles.resolve("orchestrator.md").writeText("Review everything.")
    assertEquals("orchestrator", assertIs<ProjectRole.Found>(folder.role()).role?.name)
    roles.resolve("project.md").writeText("Keep now.md short.")
    assertEquals("project", assertIs<ProjectRole.Found>(folder.role()).role?.name)
  }

  @Test
  fun aProjectRoleThatCannotBeReadDoesNotFallBackInSilence() {
    roles.resolve("orchestrator.md").writeText("Review everything.")
    roles.resolve("project.md").writeText("x".repeat(256 * 1024 + 1))
    assertEquals(ProjectRole.Unreadable("roles/project.md is longer than 256 KiB"), folder.role())
  }
}
