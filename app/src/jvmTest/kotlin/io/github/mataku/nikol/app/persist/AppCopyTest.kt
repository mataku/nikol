package io.github.mataku.nikol.app.persist

import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AppCopyTest {
  @Test
  fun onlyTheInstalledAppUsesTheSharedFiles() {
    assertNull(AppCopy.tag(File("/Applications/Nikol.app/Contents/app/resources/nikol-terminal-server")))
    val build = AppCopy.tag(File("/src/nikol/build/compose/binaries/main/app/Nikol.app/Contents/app/resources/nikol-terminal-server"))
    val other = AppCopy.tag(File("/src/other/build/compose/binaries/main/app/Nikol.app/Contents/app/resources/nikol-terminal-server"))
    assertNotNull(build)
    assertNotEquals(build, other)
  }

  @Test
  fun theAppInstalledUnderItsOldNameStillUsesTheSharedFiles() {
    assertNull(AppCopy.tag(File("/Applications/nikol.app/Contents/app/resources/nikol-terminal-server")))
  }
}
