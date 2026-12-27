package io.github.mataku.nikol.app.control

import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OrchestratorFolderTest {
  private val root = Files.createTempDirectory("nikol-orchestrator")
  private val roles = Files.createDirectories(root.resolve("roles"))
  private val folder = OrchestratorFolder(RoleFiles(roles), root.resolve("support/orchestrator"))

  @AfterTest
  fun cleanUp() {
    root.deleteRecursively()
  }

  @Test
  fun readsTheOrchestratorsRoleAndNothingWithoutOne() {
    assertNull(folder.read())
    roles.resolve("orchestrator.md").writeText("---\nagent: codex\n---\nReview everything.")
    assertEquals("codex", folder.read()?.agent)
  }

  @Test
  fun writesEachFileInItsOwnFolder() {
    assertTrue(folder.write(mapOf("prompt.md" to "guide", "start.sh" to "#!/bin/sh")))
    assertEquals("guide", root.resolve("support/orchestrator/prompt.md").readText())
    assertEquals("#!/bin/sh", root.resolve("support/orchestrator/start.sh").readText())
  }

  @Test
  fun aFileThatCannotBeWrittenLeavesNoTemporaryFileBehind() {
    val place = Files.createDirectories(root.resolve("support/orchestrator/prompt.md"))
    place.resolve("inside").writeText("x")
    assertFalse(folder.write(mapOf("prompt.md" to "guide")))
    assertEquals(listOf("prompt.md"), Files.list(root.resolve("support/orchestrator")).use { it.map { p -> p.fileName.toString() }.toList() })
  }

  @Test
  fun aLinkLeftInTheFolderIsReplacedNotWrittenThrough() {
    val outside = root.resolve("outside.txt").apply { writeText("keep") }
    Files.createDirectories(root.resolve("support/orchestrator"))
    Files.createSymbolicLink(root.resolve("support/orchestrator/prompt.md"), outside)
    assertTrue(folder.write(mapOf("prompt.md" to "guide")))
    assertEquals("keep", outside.readText())
    assertFalse(Files.isSymbolicLink(root.resolve("support/orchestrator/prompt.md")))
  }
}
