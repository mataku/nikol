package io.github.mataku.nikol.control

import io.github.mataku.nikol.run.ORCHESTRATOR_ROLE
import io.github.mataku.nikol.run.fields
import io.github.mataku.nikol.run.parseRole
import io.github.mataku.nikol.run.roleFieldsProblem
import java.nio.file.Files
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

  @Test
  fun everyBundledTemplateIsARoleThatCanBeUsedAsItIs() {
    assertEquals(listOf(ORCHESTRATOR_ROLE, "implement", "review"), RoleTemplates.NAMES)
    for (name in RoleTemplates.NAMES) {
      val role = parseRole(name, RoleTemplates.bundled(name))
      assertNull(roleFieldsProblem(role.fields), name)
      assertNull(role.model, name)
      assertTrue(role.instructions.isNotBlank(), name)
    }
    assertTrue("nikol agent roles" in parseRole(ORCHESTRATOR_ROLE, RoleTemplates.bundled(ORCHESTRATOR_ROLE)).instructions)
  }

  @Test
  fun showingWritesTheBundledTextOverWhatIsThere() {
    Files.createDirectories(folder)
    folder.resolve("review.md").writeText("old")
    assertTrue(templates.write())
    for (name in RoleTemplates.NAMES) assertEquals(RoleTemplates.bundled(name), folder.resolve("$name.md").readText())
  }

  @Test
  fun aFolderThatIsALinkIsNotWrittenInto() {
    val roles = Files.createDirectories(root.resolve("roles"))
    Files.createSymbolicLink(folder, roles)
    assertFalse(templates.write())
    assertFalse(Files.exists(roles.resolve("orchestrator.md")))
  }

  @Test
  fun aLinkInTheFolderIsReplacedRatherThanFollowed() {
    Files.createDirectories(folder)
    val outside = root.resolve("mine.md").also { it.writeText("mine") }
    Files.createSymbolicLink(folder.resolve("review.md"), outside)
    assertTrue(templates.write())
    assertFalse(folder.resolve("review.md").isSymbolicLink())
    assertEquals("mine", outside.readText())
  }
}
