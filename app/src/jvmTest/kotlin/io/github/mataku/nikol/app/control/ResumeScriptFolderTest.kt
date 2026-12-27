package io.github.mataku.nikol.app.control

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ResumeScriptFolderTest {
  private val root = Files.createTempDirectory("nikol-resume").toRealPath()
  private val runs = Files.createDirectories(root.resolve("runs"))
  private val scripts = ResumeScriptFolder(runs, root.resolve("resume"), wallClock = { RunFolders.KEEP_MILLIS + 1_000 })

  @AfterTest
  fun cleanUp() {
    root.deleteRecursively()
  }

  @Test
  fun aRunFolderIsAFolderRightUnderTheRuns() {
    val run = Files.createDirectories(runs.resolve("4-1"))
    assertTrue(scripts.isRunFolder(run.toString()))
    assertFalse(scripts.isRunFolder(runs.resolve("5-1").toString()))
    assertFalse(scripts.isRunFolder(Files.createDirectories(root.resolve("elsewhere")).toString()))
    assertFalse(scripts.isRunFolder(Files.createDirectories(run.resolve("inner")).toString()))
    assertFalse(scripts.isRunFolder("$runs/4-1/../4-1"))
    assertFalse(scripts.isRunFolder("runs/4-1"))
  }

  @Test
  fun aLinkIsNotARunFolder() {
    val outside = Files.createDirectories(root.resolve("outside"))
    assertFalse(scripts.isRunFolder(Files.createSymbolicLink(runs.resolve("6-1"), outside).toString()))
  }

  @Test
  fun aScriptIsWrittenOutsideTheRunFolders() {
    val path = scripts.write(4, "#!/bin/sh\n")!!
    assertEquals(root.resolve("resume/4.sh").toString(), path)
    assertEquals("#!/bin/sh\n", root.resolve("resume/4.sh").readText())
  }

  @Test
  fun aScriptIsNotWrittenWhereItsPathCouldNotBeTyped() {
    val odd = ResumeScriptFolder(runs, root.resolve("re\\sume"))
    assertEquals(null, odd.write(4, "#!/bin/sh\n"))
    assertFalse(root.resolve("re\\sume").exists())
  }

  @Test
  fun aLinkInPlaceOfTheScriptIsReplacedNotFollowed() {
    val target = root.resolve("target.txt").apply { writeText("keep") }
    Files.createDirectories(root.resolve("resume"))
    Files.createSymbolicLink(root.resolve("resume/4.sh"), target)
    scripts.write(4, "#!/bin/sh\n")
    assertEquals("keep", target.readText())
    assertFalse(Files.isSymbolicLink(root.resolve("resume/4.sh")))
  }

  @Test
  fun aScriptFolderThatIsALinkIsNotWritten() {
    val outside = Files.createDirectories(root.resolve("outside"))
    Files.createSymbolicLink(root.resolve("resume"), outside)
    assertEquals(null, scripts.write(4, "#!/bin/sh\n"))
    assertFalse(outside.resolve("4.sh").exists())
  }

  @Test
  fun oldScriptsAreRemoved() {
    val old = scripts.write(4, "old").let { Path.of(it!!) }
    Files.setLastModifiedTime(old, FileTime.fromMillis(0))
    val recent = scripts.write(5, "recent").let { Path.of(it!!) }
    Files.setLastModifiedTime(recent, FileTime.fromMillis(RunFolders.KEEP_MILLIS))
    scripts.removeOld()
    assertFalse(old.exists())
    assertTrue(recent.exists())
  }

  @Test
  fun aPromptLiesBesideItsScriptUntilItsRunIsCleaned() {
    for (run in listOf(1, 2, 3)) {
      scripts.write(run, "#!/bin/sh\n", "Do $run.")
      if (run != 3) Files.setLastModifiedTime(Path.of(scripts.promptPath(run)), FileTime.fromMillis(1_000))
    }
    scripts.removePrompts(kept = setOf(1), since = 2_000)
    assertEquals(listOf(true, false, true), listOf(1, 2, 3).map { Files.exists(Path.of(scripts.promptPath(it))) })
    assertTrue(Files.exists(root.resolve("resume/2.sh")))
  }
}
