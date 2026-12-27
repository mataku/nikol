package io.github.mataku.nikol.app.persist

import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class WindowFileTest {
  private val directory = Files.createTempDirectory("nikol-window")
  private val path = directory.resolve("nested/window.json")

  @AfterTest
  fun cleanUp() {
    directory.deleteRecursively()
  }

  @Test
  fun theLastPlaceIsWrittenByTheTimeTheFileIsClosed() {
    val file = WindowFile(path)
    file.changed(SavedWindow(0, 0, 800, 600))
    file.changed(SavedWindow(10, 20, 900, 700))
    file.close()
    assertEquals(SavedWindow(10, 20, 900, 700), loadWindow(path))
  }

  @Test
  fun aPlaceReportedAfterClosingIsIgnored() {
    val file = WindowFile(path)
    file.changed(SavedWindow(0, 0, 800, 600))
    file.close()
    file.changed(SavedWindow(10, 20, 900, 700))
    assertEquals(SavedWindow(0, 0, 800, 600), loadWindow(path))
  }

  @Test
  fun closingWithoutAChangeWritesNothing() {
    WindowFile(path).close()
    assertFalse(path.exists())
  }

  @Test
  fun aMissingOrBrokenFileLoadsAsNothing() {
    assertNull(loadWindow(path))
    path.parent.toFile().mkdirs()
    path.writeText("{")
    assertNull(loadWindow(path))
  }

  @Test
  fun aFolderInThePlaceOfTheFileLoadsAsNothing() {
    Files.createDirectories(path)
    assertNull(loadWindow(path))
  }
}
