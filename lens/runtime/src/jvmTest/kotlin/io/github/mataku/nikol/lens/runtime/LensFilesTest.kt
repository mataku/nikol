package io.github.mataku.nikol.lens.runtime

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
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
    root.deleteRecursively()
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

  // A worker can write its run folder, and a lens is told where its report is.
  @Test
  fun refusesAFileReachedThroughALinkInsideTheRunsFolder() {
    val runs = home.resolve("runs")
    val run = runs.resolve("7-1").createDirectories()
    home.resolve("secret").writeText("key")
    home.resolve("notes").createDirectories().resolve("a").writeText("note")
    run.resolve("plain.md").writeText("report")
    Files.createSymbolicLink(run.resolve("result.md"), home.resolve("secret"))
    Files.createSymbolicLink(run.resolve("sub"), home.resolve("notes"))
    Files.createSymbolicLink(home.resolve("alias"), run)
    val guarded = LensFiles(home, unlinked = runs)

    assertEquals("report", guarded.read(run.resolve("plain.md").toString()))
    assertNull(guarded.read(run.resolve("result.md").toString()))
    assertNull(guarded.read("~/runs/7-1/result.md"))
    assertNull(guarded.read(run.resolve("sub/a").toString()))
    assertNull(guarded.read("~/alias/result.md"))
    assertEquals("report", guarded.read("~/alias/plain.md"))
    run.resolve("deep").createDirectories().resolve("a").writeText("deep")
    assertNull(guarded.read(run.resolve("deep/a").toString()))
    assertNull(guarded.read(runs.resolve("loose.md").also { it.writeText("x") }.toString()))
    assertEquals("note", guarded.read("~/notes/a"))
    assertEquals("key", LensFiles(home).read(run.resolve("result.md").toString()))
  }

  // ".." after a link names the folder above the link's target, as the system reads it.
  @Test
  fun aGuardedReadFollowsLinksAndDotsOutsideTheRunsFolderAsAnUnguardedOne() {
    val runs = home.resolve("runs").createDirectories()
    val guarded = LensFiles(home, unlinked = runs)
    outside.resolve("secret").writeText("x")
    outside.resolve("dir").createDirectories()
    home.resolve("dotfiles").createDirectories().resolve("plan").writeText("plan")
    home.resolve("top").writeText("top")
    Files.createSymbolicLink(home.resolve("out"), outside.resolve("dir"))
    Files.createSymbolicLink(home.resolve("linked"), home.resolve("dotfiles"))

    assertNull(guarded.read("~/out/../secret"))
    assertEquals("plan", guarded.read("~/linked/plan"))
    assertEquals("top", guarded.read("~/linked/../top"))
    assertEquals("top", guarded.read("~/./dotfiles/../top"))
    assertNull(guarded.read("~/missing"))
    assertNull(guarded.read(outside.resolve("secret").toString()))
  }

  @Test
  fun refusesAReportThatIsAnotherFilesSecondName() {
    val runs = home.resolve("runs")
    val run = runs.resolve("7-1").createDirectories()
    Files.createLink(run.resolve("result.md"), home.resolve("secret").also { it.writeText("key") })
    assertNull(LensFiles(home, unlinked = runs).read(run.resolve("result.md").toString()))
  }

  // macOS finds a file under any spelling of its name's case, so the runs folder is known by the file it is.
  @Test
  fun theRunsFolderIsGuardedUnderAnotherSpellingOfItsName() {
    val runs = home.resolve("runs")
    val run = runs.resolve("7-1").createDirectories()
    home.resolve("secret").writeText("key")
    Files.createSymbolicLink(run.resolve("result.md"), home.resolve("secret"))
    val spelled = home.resolve("RUNS/7-1/result.md")
    if (!Files.exists(spelled)) return
    assertNull(LensFiles(home, unlinked = runs).read(spelled.toString()))
  }

  @Test
  fun aFolderReachedThroughALinkInsideTheRunsFolderIsNotListed() {
    val runs = home.resolve("runs")
    val run = runs.resolve("7-1").createDirectories()
    home.resolve("notes").createDirectories().resolve("a").writeText("note")
    Files.createSymbolicLink(run.resolve("sub"), home.resolve("notes"))
    val guarded = LensFiles(home, unlinked = runs)
    assertNull(guarded.list(run.resolve("sub").toString()))
    assertNull(guarded.resolve(run.resolve("sub").toString()))
    assertTrue("\"name\":\"sub\"" in guarded.list(run.toString())!!)
    assertTrue("\"name\":\"a\"" in guarded.list("~/notes")!!)
  }

  @Test
  fun aPathThatLeavesTheRunsFolderAgainIsRefused() {
    val runs = home.resolve("runs")
    runs.resolve("7-1").createDirectories()
    home.resolve("top").writeText("top")
    assertNull(LensFiles(home, unlinked = runs).read("~/runs/7-1/../../top"))
  }

  @Test
  fun aGuardedReadKeepsTheSizeLimit() {
    val runs = home.resolve("runs")
    val run = runs.resolve("7-1").createDirectories()
    run.resolve("result.md").writeText("x".repeat(17))
    home.resolve("big").writeText("x".repeat(17))
    val guarded = LensFiles(home, maxBytes = 16, unlinked = runs)
    assertNull(guarded.read(run.resolve("result.md").toString()))
    assertNull(guarded.read("~/big"))
  }

  @Test
  fun theRunsFolderMayBeMadeAfterTheFirstRead() {
    val runs = home.resolve("runs")
    val guarded = LensFiles(home, unlinked = runs)
    home.resolve("secret").writeText("key")
    assertEquals("key", guarded.read("~/secret"))
    Files.createSymbolicLink(runs.resolve("7-1").createDirectories().resolve("result.md"), home.resolve("secret"))
    assertNull(guarded.read("~/runs/7-1/result.md"))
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
