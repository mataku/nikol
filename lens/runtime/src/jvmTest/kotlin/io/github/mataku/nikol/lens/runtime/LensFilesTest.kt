package io.github.mataku.nikol.lens.runtime

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LensFilesTest {
  private val root: Path = Files.createTempDirectory("nikol-lens-files")
  private val home: Path = root.resolve("home").createDirectories()
  private val outside: Path = root.resolve("outside").createDirectories()
  private val files = LensFiles(home, maxBytes = 16)

  @AfterTest
  fun cleanUp() {
    root.toFile().deleteRecursively()
  }

  @Test
  fun readsAFileUnderHomeByTildeOrFullPath() {
    home.resolve("state").createDirectories().resolve("plan.json").writeText("{}")
    assertEquals("{}", files.read("~/state/plan.json"))
    assertEquals("{}", files.read(home.resolve("state/plan.json").toString()))
  }

  @Test
  fun refusesFilesOutsideHome() {
    outside.resolve("secret").writeText("x")
    assertNull(files.read(outside.resolve("secret").toString()))
    assertNull(files.read("~/../outside/secret"))
  }

  @Test
  fun refusesALinkThatLeadsOutsideHome() {
    outside.resolve("secret").writeText("x")
    Files.createSymbolicLink(home.resolve("link"), outside.resolve("secret"))
    assertNull(files.read("~/link"))
  }

  @Test
  fun refusesAFileLargerThanTheLimit() {
    home.resolve("big").writeText("x".repeat(17))
    assertNull(files.read("~/big"))
  }

  @Test
  fun listsAFolderWithModificationTimes() {
    home.resolve("a.json").writeText("1")
    val listed = files.list("~")!!
    assertTrue("\"name\":\"a.json\"" in listed, listed)
    assertNull(files.list(outside.toString()))
  }

  @Test
  fun marksFoldersAndLinksToFoldersUnderHome() {
    home.resolve("docs").createDirectories()
    home.resolve("a.json").writeText("1")
    Files.createSymbolicLink(home.resolve("docs-link"), home.resolve("docs"))
    Files.createSymbolicLink(home.resolve("outside-link"), outside)
    val listed = files.list("~")!!
    for ((name, folder) in listOf("docs" to true, "a.json" to false, "docs-link" to true, "outside-link" to false)) {
      assertTrue("\"name\":\"$name\",\"modified\":" in listed && Regex("\"name\":\"$name\"[^}]*\"folder\":$folder").containsMatchIn(listed), "$name in $listed")
    }
  }

  @Test
  fun aBrokenLinkDoesNotHideTheRestOfTheFolder() {
    home.resolve("a.json").writeText("1")
    Files.createSymbolicLink(home.resolve("gone"), home.resolve("missing"))
    val listed = files.list("~")
    assertTrue(listed != null && "\"name\":\"a.json\"" in listed && "\"name\":\"gone\"" in listed, listed)
  }

  @Test
  fun aBrokenLinkDoesNotHideChangesFromTheWatch() {
    Files.createSymbolicLink(home.resolve("gone"), home.resolve("missing"))
    val before = files.signature(home.toRealPath())
    home.resolve("a.json").writeText("1")
    assertTrue(before != files.signature(home.toRealPath()))
  }
}
