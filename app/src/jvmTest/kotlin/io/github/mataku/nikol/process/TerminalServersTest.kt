package io.github.mataku.nikol.process

import io.github.mataku.nikol.session.KeptServer
import io.github.mataku.nikol.session.SessionHost
import io.github.mataku.nikol.state.KeptTerminals
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.Theme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TerminalServersTest {
  @Test
  fun onlyTheInstalledAppUsesTheSharedFiles() {
    assertNull(TerminalServers.copyTag(File("/Applications/Nikol.app/Contents/app/resources/nikol-terminal-server")))
    val build = TerminalServers.copyTag(File("/src/nikol/build/compose/binaries/main/app/Nikol.app/Contents/app/resources/nikol-terminal-server"))
    val other = TerminalServers.copyTag(File("/src/other/build/compose/binaries/main/app/Nikol.app/Contents/app/resources/nikol-terminal-server"))
    assertNotNull(build)
    assertNotEquals(build, other)
  }

  @Test
  fun theAppInstalledUnderItsOldNameStillUsesTheSharedFiles() {
    assertNull(TerminalServers.copyTag(File("/Applications/nikol.app/Contents/app/resources/nikol-terminal-server")))
  }

  @Test
  fun aSnapshotThatCannotBeReadLeavesTheProgramAndStartsAShell() {
    var left = false
    var started = false
    val kept = object : KeptServer {
      override fun kept() = KeptTerminals.NONE

      override fun attach(live: String, size: GridSize, theme: Theme) =
        KeptServer.Reattached.Running(RemoteProcess(startServer(), emptyList(), emptyMap()), byteArrayOf(1, 2, 3), emptyList()) { left = true }

      override fun keepOnQuit() = Unit

      override fun discard(lives: Set<String>) = Unit
    }
    val host = SessionHost(Theme.DEFAULT, kept) {
      started = true
      RemoteProcess(startServer(), listOf("/bin/sh", "-c", "sleep 1"), emptyMap())
    }
    host.create(TerminalId(1), GridSize(80, 24), null, null, "a".repeat(32)) {}
    assertTrue(left)
    assertTrue(started)
    assertEquals(true, host.session(TerminalId(1)) != null)
    host.close(TerminalId(1))
  }
}
