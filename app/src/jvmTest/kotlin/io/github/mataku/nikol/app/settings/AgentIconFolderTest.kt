package io.github.mataku.nikol.app.settings

import java.nio.file.Files
import kotlin.io.path.createDirectory
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class AgentIconFolderTest {
  private val root = Files.createTempDirectory("nikol-icons")
  private val folder = AgentIconFolder(root.resolve("icons").createDirectory())

  @Test
  fun readsTheIconFilesOfKnownAgents() {
    folder.folder.resolve("claude-code.svg").writeText("<svg/>")
    folder.folder.resolve("codex-dark.svg").writeText("<svg id='dark'/>")
    folder.folder.resolve("cargo.svg").writeText("<svg/>")
    assertEquals(mapOf("claude-code.svg" to "<svg/>", "codex-dark.svg" to "<svg id='dark'/>"), folder.read())
  }

  @Test
  fun aMissingFolderHasNoIcons() {
    assertEquals(emptyMap(), AgentIconFolder(root.resolve("missing")).read())
  }

  @Test
  fun aFileOverTheLimitIsLeftOut() {
    folder.folder.resolve("codex.svg").writeText("x".repeat(64 * 1024 + 1))
    assertEquals(emptyMap(), folder.read())
  }

  @Test
  fun aLinkToAFileOutsideTheFolderIsNotFollowed() {
    val outside = root.resolve("secret.svg").also { it.writeText("<svg/>") }
    folder.folder.resolve("codex.svg").createSymbolicLinkPointingTo(outside)
    assertEquals(emptyMap(), folder.read())
  }
}
