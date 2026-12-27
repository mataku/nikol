package io.github.mataku.nikol.app.git

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReadGitFileTest {
  private val folder = Files.createTempDirectory("nikol-git").toRealPath()

  @AfterTest
  fun removeFolder() {
    folder.deleteRecursively()
  }

  @Test
  fun readsASmallRegularFile() {
    folder.resolve("HEAD").writeText("ref: refs/heads/main\n")
    assertEquals("ref: refs/heads/main\n", readGitFile("$folder/HEAD"))
  }

  @Test
  fun aLinkIsNotFollowed() {
    Files.createSymbolicLink(folder.resolve("HEAD"), Path.of("/dev/zero"))
    assertNull(readGitFile("$folder/HEAD"))
  }

  @Test
  fun aFileOverTheLimitIsNotRead() {
    folder.resolve("HEAD").writeText("a".repeat(5000))
    assertNull(readGitFile("$folder/HEAD"))
  }

  @Test
  fun aFolderIsNotRead() {
    Files.createDirectory(folder.resolve(".git"))
    assertNull(readGitFile("$folder/.git"))
  }
}
