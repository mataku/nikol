package io.github.mataku.nikol.mod

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ModSvgFilesTest {
  private val root: Path = Files.createTempDirectory("nikol-mod-svg")
  private val mod: Path = root.resolve("mods/inbox").createDirectories()
  private val other: Path = root.resolve("mods/other").createDirectories()
  private val svgs = ModSvgFiles(maxBytes = 32)

  @AfterTest
  fun cleanUp() {
    root.toFile().deleteRecursively()
  }

  @Test
  fun readsAnSvgInTheModsFolder() {
    mod.resolve("icons").createDirectories().resolve("inbox.svg").writeText("<svg/>")
    assertEquals("<svg/>", svgs.read(mod, "icons/inbox.svg"))
    assertNull(svgs.read(mod, "missing.svg"))
  }

  @Test
  fun refusesAnSvgOfAnotherMod() {
    other.resolve("play.svg").writeText("<svg/>")
    assertNull(svgs.read(mod, "../other/play.svg"))
    Files.createSymbolicLink(mod.resolve("play.svg"), other.resolve("play.svg"))
    assertNull(svgs.read(mod, "play.svg"))
  }

  @Test
  fun refusesAFileLargerThanTheLimit() {
    mod.resolve("big.svg").writeText("x".repeat(33))
    assertNull(svgs.read(mod, "big.svg"))
  }

  @Test
  fun readsTheFileAgainOnlyAfterItChanges() {
    val file = mod.resolve("inbox.svg")
    file.writeText("<svg/>")
    Files.setLastModifiedTime(file, FileTime.fromMillis(1_000))
    val first = svgs.read(mod, "inbox.svg")
    assertEquals(true, first === svgs.read(mod, "inbox.svg"))
    file.writeText("<svg></svg>")
    Files.setLastModifiedTime(file, FileTime.fromMillis(2_000))
    assertEquals("<svg></svg>", svgs.read(mod, "inbox.svg"))
  }
}
