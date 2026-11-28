package io.github.mataku.nikol.mod

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModDataTest {
  private val root: Path = Files.createTempDirectory("nikol-mod-data")
  private val data = ModData(root.resolve("mod-data"), maxBytes = 32)

  @AfterTest
  fun cleanUp() {
    root.toFile().deleteRecursively()
  }

  @Test
  fun writesAndReadsAFileInTheModsOwnFolder() {
    assertTrue(data.write("inbox", "state/done.json", "{}"))
    assertEquals("{}", Files.readString(root.resolve("mod-data/inbox/state/done.json")))
    assertEquals("{}", data.read("inbox", "state/done.json"))
    assertNull(data.read("inbox", "missing.json"))
    assertNull(data.read("other", "state/done.json"))
  }

  @Test
  fun refusesPathsThatLeaveTheModsFolder() {
    assertFalse(data.write("inbox", "../other/done.json", "{}"))
    assertFalse(data.write("inbox", "/tmp/done.json", "{}"))
    assertFalse(data.write("../inbox", "done.json", "{}"))
    assertFalse(root.resolve("mod-data/other").exists())
  }

  @Test
  fun refusesALinkThatLeadsOutOfTheModsFolder() {
    val outside = root.resolve("outside").createDirectories()
    outside.resolve("secret").writeText("x")
    root.resolve("mod-data/inbox").createDirectories()
    Files.createSymbolicLink(root.resolve("mod-data/inbox/link"), outside)
    assertFalse(data.write("inbox", "link/secret", "y"))
    assertFalse(data.write("inbox", "link/made/secret", "y"))
    assertFalse(outside.resolve("made").exists())
    assertNull(data.read("inbox", "link/secret"))
    assertEquals("x", Files.readString(outside.resolve("secret")))
  }

  @Test
  fun refusesTextOverTheLimit() {
    assertFalse(data.write("inbox", "big.json", "x".repeat(33)))
    root.resolve("mod-data/inbox").createDirectories().resolve("big.json").writeText("x".repeat(33))
    assertNull(data.read("inbox", "big.json"))
  }

  @Test
  fun replacesAFileWhole() {
    assertTrue(data.write("inbox", "done.json", "{\"a\":1}"))
    assertTrue(data.write("inbox", "done.json", "{}"))
    assertEquals("{}", data.read("inbox", "done.json"))
    assertEquals(listOf("done.json"), Files.list(root.resolve("mod-data/inbox")).use { it.map { p -> p.fileName.toString() }.toList() })
  }
}
