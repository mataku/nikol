package io.github.mataku.nikol.persist

import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LayoutFileTest {
  private val directory = Files.createTempDirectory("nikol-layout")
  private val path = directory.resolve("nested/workspaces.json")
  private val backup = directory.resolve("nested/workspaces.json.bak")
  private val layout = SavedLayout(workspaces = listOf(SavedWorkspace(0, listOf(SavedTab("/Users/me")))))

  @AfterTest
  fun cleanUp() {
    directory.toFile().deleteRecursively()
  }

  private fun await(condition: () -> Boolean) {
    val deadline = System.nanoTime() + 5_000_000_000
    while (!condition() && System.nanoTime() < deadline) @Suppress("SleepCall") Thread.sleep(10)
    assertTrue(condition())
  }

  @Test
  fun saveNowWritesBeforeReturningAndOnlyTheUserCanReadIt() {
    LayoutFile(path, LayoutLoad.Missing).saveNow(layout)
    assertEquals(LayoutLoad.Loaded(layout), loadLayout(path))
    assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(path)))
  }

  @Test
  fun aChangeIsWrittenFromTheSourceOnceItSettles() {
    val file = LayoutFile(path, LayoutLoad.Missing, debounceMillis = 100)
    var reads = 0
    file.source = { reads++; layout }
    file.changed()
    file.changed()
    file.changed()
    await { path.exists() }
    assertEquals(LayoutLoad.Loaded(layout), loadLayout(path))
    assertEquals(1, reads)
  }

  @Test
  fun nothingIsWrittenWhenTheSourceHasNothing() {
    val file = LayoutFile(path, LayoutLoad.Missing, debounceMillis = 100)
    file.changed()
    file.close()
    assertFalse(path.exists())
  }

  @Test
  fun anUnusableFileIsKeptAsABackup() {
    Files.createDirectories(path.parent)
    path.writeText("{ broken")
    LayoutFile(path, loadLayout(path)).saveNow(layout)
    assertEquals("{ broken", backup.readText())
    assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(backup)))
    assertEquals(LayoutLoad.Loaded(layout), loadLayout(path))
  }

  @Test
  fun discardRemovesTheFileAndItsBackup() {
    Files.createDirectories(path.parent)
    backup.writeText("{}")
    val file = LayoutFile(path, LayoutLoad.Missing, debounceMillis = 100)
    file.saveNow(layout)
    file.discard()
    file.close()
    assertFalse(path.exists())
    assertFalse(backup.exists())
  }

  @Test
  fun aMissingFileLoadsAsMissing() {
    assertEquals(LayoutLoad.Missing, loadLayout(path))
  }

  @Test
  fun aFileLargerThanTheLimitIsUnusable() {
    Files.createDirectories(path.parent)
    path.writeText("{}" + " ".repeat(MAX_LAYOUT_BYTES.toInt()))
    assertEquals(LayoutLoad.Unusable, loadLayout(path))
  }

  @Test
  fun aNamedPipeIsUnusableRatherThanWaitedOn() {
    Files.createDirectories(path.parent)
    ProcessBuilder("mkfifo", path.toString()).start().waitFor()
    assertEquals(LayoutLoad.Unusable, loadLayout(path))
  }
}
