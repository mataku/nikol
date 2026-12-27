package io.github.mataku.nikol.app.settings

import io.github.mataku.nikol.settings.core.LoadedSettings
import io.github.mataku.nikol.settings.core.MAX_SETTINGS_BYTES
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsCodec
import io.github.mataku.nikol.settings.core.SettingsLoad
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.isSymbolicLink
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsFileTest {
  private val directory: Path = Files.createTempDirectory("nikol-settings")
  private val path = directory.resolve("nested/settings.json")
  private val file = SettingsFile(path)

  @AfterTest
  fun clean() {
    directory.deleteRecursively()
  }

  @Test
  fun aMissingFileReadsAsNull() {
    assertNull(file.read())
  }

  @Test
  fun aFileLargerThanTheLimitCannotBeReadAndIsNotTakenAsMissing() {
    file.write("{}" + " ".repeat(MAX_SETTINGS_BYTES.toInt()))
    assertFailsWith<IOException> { file.read() }
  }

  @Test
  fun aSettingsPathThatIsNotARegularFileCannotBeRead() {
    path.createDirectories()
    assertFailsWith<IOException> { file.read() }
    val pipe = directory.resolve("pipe.json")
    ProcessBuilder("mkfifo", pipe.toString()).start().waitFor()
    assertFailsWith<IOException> { SettingsFile(pipe).read() }
  }

  @Test
  fun writingCreatesTheDirectoryAndLeavesNoTemporaryFile() {
    file.write("{}")
    assertEquals("{}", file.read())
    assertEquals(listOf("settings.json"), path.parent.listDirectoryEntries().map { it.fileName.toString() })
  }

  @Test
  fun backUpMovesTheFileAside() {
    file.write("{\"fontSize\": \"big\"}")
    file.backUp()
    assertFalse(path.exists())
    assertEquals("{\"fontSize\": \"big\"}", path.resolveSibling("settings.json.bak").readText())
  }

  @Test
  fun theSaverWritesTheLatestSettings() {
    val saver = SettingsSaver(file, SettingsLoad.OK)
    saver.save(Settings(fontSize = 15))
    saver.save(Settings(fontSize = 16))
    saver.close()
    assertEquals(SettingsCodec.load(file.read()), LoadedSettings(Settings(fontSize = 16), SettingsLoad.OK))
  }

  @Test
  fun aPartlyReadFileIsBackedUpOnceBeforeTheFirstWrite() {
    path.parent.toFile().mkdirs()
    path.writeText("{\"fontSize\": \"big\"}")
    val saver = SettingsSaver(file, SettingsLoad.PARTIAL)
    saver.save(Settings(fontSize = 15))
    saver.close()
    val saver2 = SettingsSaver(file, SettingsLoad.OK)
    saver2.save(Settings(fontSize = 16))
    saver2.close()
    assertEquals("{\"fontSize\": \"big\"}", path.resolveSibling("settings.json.bak").readText())
    assertEquals(16, SettingsCodec.load(file.read()).settings.fontSize)
  }

  @Test
  fun writingThroughALinkedFileKeepsTheLinkAndChangesItsTarget() {
    val dotfiles = directory.resolve("dotfiles").createDirectories()
    dotfiles.resolve("settings.json").writeText("{}")
    path.parent.createDirectories()
    Files.createSymbolicLink(path, dotfiles.resolve("settings.json"))

    file.write("{\"fontSize\": 16}")

    assertTrue(path.isSymbolicLink())
    assertEquals("{\"fontSize\": 16}", dotfiles.resolve("settings.json").readText())
    assertEquals(listOf("settings.json"), dotfiles.listDirectoryEntries().map { it.fileName.toString() })
  }

  @Test
  fun writingThroughALinkToAMissingFileCreatesTheTarget() {
    val dotfiles = directory.resolve("dotfiles").createDirectories()
    path.parent.createDirectories()
    Files.createSymbolicLink(path, path.parent.relativize(dotfiles.resolve("settings.json")))

    file.write("{}")

    assertTrue(path.isSymbolicLink())
    assertEquals("{}", dotfiles.resolve("settings.json").readText())
  }

  @Test
  fun writingUnderALinkedFolderWritesIntoTheTarget() {
    val dotfiles = directory.resolve("dotfiles").createDirectories()
    Files.createSymbolicLink(directory.resolve("nested"), dotfiles)

    file.write("{}")

    assertEquals("{}", dotfiles.resolve("settings.json").readText())
  }

  @Test
  fun aRelativeLinkInsideALinkedFolderIsFollowedFromWhereTheFolderReallyIs() {
    val dotfiles = directory.resolve("dotfiles").createDirectories()
    val real = dotfiles.resolve("config").createDirectories()
    dotfiles.resolve("shared").createDirectories().resolve("settings.json").writeText("{}")
    Files.createSymbolicLink(directory.resolve("nested"), real)
    Files.createSymbolicLink(real.resolve("settings.json"), Path.of("../shared/settings.json"))
    file.write("{\"fontSize\": 16}")
    assertEquals("{\"fontSize\": 16}", dotfiles.resolve("shared/settings.json").readText())
    assertTrue(real.resolve("settings.json").isSymbolicLink())
  }

  @Test
  fun backUpOfALinkedFileMovesTheTargetAsideAndKeepsTheLink() {
    val dotfiles = directory.resolve("dotfiles").createDirectories()
    dotfiles.resolve("settings.json").writeText("{\"fontSize\": \"big\"}")
    path.parent.createDirectories()
    Files.createSymbolicLink(path, dotfiles.resolve("settings.json"))

    file.backUp()

    assertTrue(path.isSymbolicLink())
    assertEquals("{\"fontSize\": \"big\"}", dotfiles.resolve("settings.json.bak").readText())
  }

  @Test
  fun writingKeepsThePermissionsOfTheFileItReplaces() {
    file.write("{}")
    Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-r--r--"))
    file.write("{\"fontSize\": 13}")
    assertEquals("rw-r--r--", PosixFilePermissions.toString(Files.getPosixFilePermissions(path)))
  }

  @Test
  fun aReadOnlyFileIsWrittenAndStaysReadOnly() {
    file.write("{}")
    Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("r--r--r--"))
    file.write("{\"fontSize\": 13}")
    assertEquals("{\"fontSize\": 13}", path.readText())
    assertEquals("r--r--r--", PosixFilePermissions.toString(Files.getPosixFilePermissions(path)))
  }
}
