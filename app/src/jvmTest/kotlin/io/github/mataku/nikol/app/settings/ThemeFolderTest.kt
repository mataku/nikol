package io.github.mataku.nikol.app.settings

import java.nio.file.Files
import kotlin.io.path.createDirectory
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ThemeFolderTest {
  private val root = Files.createTempDirectory("nikol-themes")
  private val folder = ThemeFolder(root.resolve("themes").createDirectory())

  @Test
  fun readsAThemeByItsFileName() {
    folder.folder.resolve("Nord").writeText("background = #2e3440")
    assertEquals("background = #2e3440", folder.read("Nord"))
    assertNull(folder.read("Missing"))
  }

  @Test
  fun aNameIsNeverTakenAsAPath() {
    root.resolve("settings.json").writeText("{}")
    assertNull(folder.read("../settings.json"))
    assertNull(folder.read(root.resolve("settings.json").toString()))
    assertNull(folder.read(".."))
  }

  @Test
  fun listsFilesInOrderWithoutHiddenFilesFoldersOrBuiltInNames() {
    for (name in listOf("Solarized", "Nord", ".DS_Store", "Light")) folder.folder.resolve(name).writeText("")
    folder.folder.resolve("nested").createDirectory()
    assertEquals(listOf("Nord", "Solarized"), folder.names())
  }

  @Test
  fun aMissingFolderHasNoThemes() {
    val missing = ThemeFolder(root.resolve("none"))
    assertEquals(emptyList(), missing.names())
    assertNull(missing.read("Nord"))
  }
}
