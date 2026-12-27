package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.app.delegation.RoleFields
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoleFilesTest {
  private val root = Files.createTempDirectory("nikol-roles")
  private val folder = root.resolve("roles")
  private val files = RoleFiles(folder)

  @AfterTest
  fun cleanUp() {
    root.deleteRecursively()
  }

  @Test
  fun theOrchestratorComesFirstEvenWithoutAFileAndTheWorkersFollowByName() {
    Files.createDirectories(folder)
    folder.resolve("review.md").writeText("---\nagent: codex\n---\nReview.")
    folder.resolve("implement.md").writeText("Implement.")
    val entries = files.entries()
    assertEquals(listOf("orchestrator", "project", "implement", "review"), entries.map { it.name })
    assertNull(entries.first().role)
    assertEquals("codex", entries.last().role?.agent)
  }

  @Test
  fun savingRereadsTheFileAndKeepsItsBody() {
    Files.createDirectories(folder)
    val file = folder.resolve("review.md")
    file.writeText("---\nagent: claude\n---\nEdited elsewhere.\n")
    assertNull(files.save("review") { it.copy(agent = "codex", effort = "high") })
    assertEquals("---\nagent: codex\neffort: high\n---\nEdited elsewhere.\n", file.readText())
  }

  @Test
  fun savingOneFieldKeepsTheOthersAsTheFileHasThemNow() {
    Files.createDirectories(folder)
    val file = folder.resolve("review.md").also { it.writeText("---\nagent: claude\n---\nReview.") }
    val shown = files.entries().last().role!!
    file.writeText("---\nagent: codex\n---\nReview.")
    assertNull(files.save("review") { it.copy(description = "Reviews") })
    assertEquals("claude", shown.agent)
    assertEquals("---\nagent: codex\ndescription: Reviews\n---\nReview.", file.readText())
  }

  @Test
  fun savingWritesThroughALinkAndKeepsIt() {
    val dotfiles = Files.createDirectories(root.resolve("dotfiles"))
    val real = dotfiles.resolve("review.md").also { it.writeText("Review.") }
    Files.createDirectories(folder)
    val link = Files.createSymbolicLink(folder.resolve("review.md"), real)
    assertNull(files.save("review") { it.copy(model = "sonnet") })
    assertTrue(link.isSymbolicLink())
    assertTrue(real.readText().startsWith("---\nmodel: sonnet\n---\n"))
  }

  @Test
  fun aFieldThatCannotBeWrittenLeavesTheFileAlone() {
    Files.createDirectories(folder)
    val file = folder.resolve("review.md").also { it.writeText("Review.") }
    assertNotNull(files.save("review") { it.copy(description = "two\nlines") })
    assertEquals("Review.", file.readText())
  }

  @Test
  fun creatingMakesTheFolderAndNeverReplacesAFile() {
    assertNull(files.create("review"))
    assertTrue(folder.resolve("review.md").exists())
    folder.resolve("review.md").writeText("Mine.")
    assertNotNull(files.create("review"))
    assertEquals("Mine.", folder.resolve("review.md").readText())
  }

  @Test
  fun aNameThatIsNotARolesIsRefused() {
    assertNotNull(files.create("../x"))
    assertNotNull(files.save("../x") { it })
    assertNotNull(files.delete("../x"))
    assertFalse(root.resolve("x.md").exists())
  }

  @Test
  fun deletingALinkLeavesTheFileItPointsTo() {
    val real = Files.createDirectories(root.resolve("dotfiles")).resolve("review.md").also { it.writeText("Review.") }
    Files.createDirectories(folder)
    Files.createSymbolicLink(folder.resolve("review.md"), real)
    assertNull(files.delete("review"))
    assertFalse(folder.resolve("review.md").exists())
    assertTrue(real.exists())
  }
}
