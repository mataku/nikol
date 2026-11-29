@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.cli

import io.github.mataku.nikol.mod.FileInfo
import io.github.mataku.nikol.mod.FileState
import io.github.mataku.nikol.mod.LintProblem
import io.github.mataku.nikol.mod.lintMods
import io.github.mataku.nikol.settings.lintSettings
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fputs
import platform.posix.mkdir
import platform.posix.mkdtemp
import platform.posix.mkfifo
import platform.posix.symlink
import platform.posix.system
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PosixLintFilesTest {
  private val root: String = memScoped { mkdtemp("/tmp/nikol-lint-XXXXXX".cstr.getPointer(this))!!.toKString() }

  @AfterTest
  fun removeTheFolder() {
    system("rm -rf '$root'")
  }

  private fun folder(path: String) {
    mkdir("$root/$path", 0x1edu)
  }

  private fun file(path: String, text: String = "") {
    val handle = fopen("$root/$path", "w")!!
    fputs(text, handle)
    fclose(handle)
  }

  @Test
  fun tellsFilesFoldersLinksOutAndMissingOnesApart() {
    folder("mods")
    folder("mods/inbox")
    file("mods/inbox/main.js", "register()")
    file("secret.js")
    symlink("$root/secret.js", "$root/mods/inbox/out.js")
    symlink("$root/mods/inbox/main.js", "$root/mods/inbox/in.js")
    symlink("$root/nowhere", "$root/mods/inbox/dangling.js")
    val inbox = "$root/mods/inbox"
    assertEquals(FileInfo(FileState.REGULAR, 10), PosixLintFiles.info("$inbox/main.js", inbox))
    assertEquals(FileInfo(FileState.REGULAR, 10), PosixLintFiles.info("$inbox/in.js", inbox))
    assertEquals(FileState.OUTSIDE, PosixLintFiles.info("$inbox/out.js", inbox).state)
    assertEquals(FileState.MISSING, PosixLintFiles.info("$inbox/none.js", inbox).state)
    assertEquals(FileState.NOT_A_FILE, PosixLintFiles.info("$inbox/dangling.js", inbox).state)
    assertEquals(FileState.NOT_A_FILE, PosixLintFiles.info("$root/mods/inbox", "$root/mods").state)
  }

  @Test
  fun listsFoldersAndLinksToFoldersOnly() {
    folder("mods")
    folder("mods/a")
    folder("dotfiles-mod")
    symlink("$root/dotfiles-mod", "$root/mods/b")
    file("mods/README.md")
    assertEquals(listOf("a", "b"), PosixLintFiles.folders("$root/mods")?.sorted())
    assertNull(PosixLintFiles.folders("$root/mods/README.md"))
    assertNull(PosixLintFiles.folders("$root/none"))
  }

  @Test
  fun readsWithinTheLimitAndNeverWaitsOnAPipe() {
    file("a.json", "{}")
    mkfifo("$root/pipe.json", 0x1a4u)
    assertEquals("{}", PosixLintFiles.read("$root/a.json", 2))
    assertNull(PosixLintFiles.read("$root/a.json", 1))
    assertNull(PosixLintFiles.read("$root/pipe.json", 1024))
  }

  @Test
  fun lintsAModLinkedInFromElsewhere() {
    folder("mods")
    folder("dotfiles-mod")
    file("dotfiles-mod/manifest.json", """{"button":{"icon":"inbox.svg"}}""")
    file("dotfiles-mod/main.js")
    symlink("$root/dotfiles-mod", "$root/mods/inbox")
    assertEquals(listOf(LintProblem("inbox/inbox.svg", "does not exist")), lintMods("$root/mods", PosixLintFiles))
  }

  @Test
  fun settingsAndAThemeLinkedInFromADotfilesFolderAreFollowed() {
    folder("dotfiles")
    folder("dotfiles/themes")
    file("dotfiles/settings.json", """{"theme":"Nord"}""")
    file("dotfiles/themes/Nord", "background = #2e3440\n")
    folder("config")
    folder("config/themes")
    symlink("$root/dotfiles/settings.json", "$root/config/settings.json")
    symlink("$root/dotfiles/themes/Nord", "$root/config/themes/Nord")
    assertEquals(emptyList(), lintSettings("$root/config", PosixLintFiles))
    assertEquals(16L, PosixLintFiles.size("$root/config/settings.json"))
    assertNull(PosixLintFiles.size("$root/config/themes"))
    assertNull(PosixLintFiles.size("$root/config/none.json"))
  }
}
