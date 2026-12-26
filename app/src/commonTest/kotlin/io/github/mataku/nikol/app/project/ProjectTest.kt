package io.github.mataku.nikol.app.project

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProjectTest {
  private val id = ProjectId("0123456789abcdef0123456789abcdef")
  private val form = ProjectForm(title = "Ruby 4.1", repositories = "/src/app")

  @Test
  fun aNewIdNamesAFolderAndDiffersEachTime() {
    assertTrue(isProjectId(newProjectId().value))
    assertNotEquals(newProjectId(), newProjectId())
  }

  @Test
  fun aPathIsNoId() {
    listOf("", "..", "../0123456789abcdef0123456789ab", "0123456789ABCDEF0123456789ABCDEF", id.value + "0").forEach { assertFalse(isProjectId(it), it) }
  }

  @Test
  fun aFormBecomesAProjectWithOneRepositoryPerLine() {
    val project = form.copy(title = " Ruby\u202E 4.1\n", description = "Upgrade\nit", instructions = " One gem at a time.\n", repositories = "/src/app\n\n ~/src/infra/ \n/src/app").toProject(id)
    assertEquals(Project(id, "Ruby 4.1", "Upgrade it", "One gem at a time.", listOf("/src/app", "~/src/infra")), project)
  }

  @Test
  fun aFormSaysWhatIsMissing() {
    assertNull(form.problem())
    assertEquals("Give the project a title", form.copy(title = " \u200B").problem())
    assertEquals("Name at least one repository folder", form.copy(repositories = " \n").problem())
    assertEquals("A repository is a folder's path that starts with / or ~/, one per line: src/app", form.copy(repositories = "src/app").problem())
    assertNotNull(form.copy(repositories = "/src/a\u0007pp").problem())
    assertNotNull(form.copy(instructions = "x".repeat(MAX_PROJECT_INSTRUCTIONS + 1)).problem())
    assertNotNull(form.copy(repositories = (0..MAX_REPOSITORIES).joinToString("\n") { "/src/$it" }).problem())
  }

  // A folder that reads as another one, or hides part of its name, is not one the user can agree to.
  @Test
  fun aFolderWithCharactersThatDoNotShowIsRefused() {
    listOf("/src/a\u202Epp", "/src/a\u200Bpp", "/src/a\u0085pp").forEach { assertNotNull(form.copy(repositories = it).problem(), it) }
  }

  @Test
  fun aFormWithAProblemBecomesNoProject() {
    assertNull(form.copy(title = "").toProject(id))
  }

  @Test
  fun editingAProjectStartsFromWhatItHolds() {
    val project = Project(id, "Ruby 4.1", "Upgrade", "One gem at a time.", listOf("/src/app", "~/src/infra"))
    assertEquals(project, ProjectForm.of(project).toProject(id))
  }

  @Test
  fun aProjectComesBackFromItsFile() {
    val project = Project(id, "Ruby 4.1", "Upgrade", "One gem\nat a time.", listOf("/src/app"), done = true)
    assertEquals(project, ProjectCodec.decode(id, ProjectCodec.encode(project)))
  }

  @Test
  fun aFileThatHoldsNoProjectIsRefused() {
    val valid = ProjectCodec.encode(Project(id, "Ruby", "", "", listOf("/src/app")))
    listOf("", "{", "[]", "{}", valid.replace("\"version\": 1", "\"version\": 2"), valid.replace("/src/app", "src/app"), valid.replace("Ruby", " ")).forEach {
      assertNull(ProjectCodec.decode(id, it), it)
    }
  }

  // An agent can write the file, so what comes from it is held to what the form allows.
  @Test
  fun hiddenCharactersInAFileDoNotReachTheTitle() {
    val text = ProjectCodec.encode(Project(id, "Ruby", "", "", listOf("/src/app"))).replace("Ruby", "Ru\\u202Eby")
    assertEquals("Ruby", ProjectCodec.decode(id, text)?.title)
  }
}
