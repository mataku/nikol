package io.github.mataku.nikol.lens.runtime

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LensSvgFilesTest {
  private val root: Path = Files.createTempDirectory("nikol-lens-svg")
  private val lens: Path = root.resolve("lenses/inbox").createDirectories()
  private val other: Path = root.resolve("lenses/other").createDirectories()
  private val svgs = LensSvgFiles(maxBytes = 32)

  @AfterTest
  fun cleanUp() {
    root.deleteRecursively()
  }

  @Test
  fun readsAnSvgInTheLensFolder() {
    lens.resolve("icons").createDirectories().resolve("inbox.svg").writeText("<svg/>")
    assertEquals("<svg/>", svgs.read(lens, "icons/inbox.svg"))
    assertNull(svgs.read(lens, "missing.svg"))
  }

  @Test
  fun refusesAnSvgOfAnotherLens() {
    other.resolve("play.svg").writeText("<svg/>")
    assertNull(svgs.read(lens, "../other/play.svg"))
    Files.createSymbolicLink(lens.resolve("play.svg"), other.resolve("play.svg"))
    assertNull(svgs.read(lens, "play.svg"))
  }

  @Test
  fun refusesAFileLargerThanTheLimit() {
    lens.resolve("big.svg").writeText("x".repeat(33))
    assertNull(svgs.read(lens, "big.svg"))
  }

  @Test
  fun readsTheFileAgainOnlyAfterItChanges() {
    val file = lens.resolve("inbox.svg")
    file.writeText("<svg/>")
    Files.setLastModifiedTime(file, FileTime.fromMillis(1_000))
    val first = svgs.read(lens, "inbox.svg")
    assertEquals(true, first === svgs.read(lens, "inbox.svg"))
    file.writeText("<svg></svg>")
    Files.setLastModifiedTime(file, FileTime.fromMillis(2_000))
    assertEquals("<svg></svg>", svgs.read(lens, "inbox.svg"))
  }

  @Test
  fun forgetsTheIconsOfAFolderNoLongerListed() {
    lens.resolve("inbox.svg").writeText("<svg/>")
    val first = svgs.read(lens, "inbox.svg")
    svgs.retainFolders(setOf(lens.toRealPath()))
    assertEquals(true, first === svgs.read(lens, "inbox.svg"))
    svgs.retainFolders(setOf(other.toRealPath()))
    assertEquals(false, first === svgs.read(lens, "inbox.svg"))
  }
}
