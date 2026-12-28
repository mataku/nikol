package io.github.mataku.nikol.app.process

import io.github.mataku.nikol.app.NEEDS_TERMINAL_SERVER
import io.github.mataku.nikol.app.session.KeptServer
import io.github.mataku.nikol.app.session.SessionHost
import io.github.mataku.nikol.app.state.KeptTerminals
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.terminal.GridSize
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.test.support.macOnly
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

  // A server that could not listen would leave kept programs out of reach, so such a folder runs the terminals inside the app.
  @Test
  fun aServerIsStartedOnlyWhereItsSocketPathFits() {
    val capacity = 103
    val fits = "/" + "a".repeat(capacity - 1 - "/$SOCKET_FILE".length)
    assertTrue(TerminalServerClient.socketFits(fits, capacity))
    assertFalse(TerminalServerClient.socketFits(fits + "a", capacity))
    // Counted in bytes, as the address holds them.
    assertFalse(TerminalServerClient.socketFits(fits.dropLast(1) + "é", capacity))
  }

  @Test
  fun theAppInstalledUnderItsOldNameStillUsesTheSharedFiles() {
    assertNull(TerminalServers.copyTag(File("/Applications/nikol.app/Contents/app/resources/nikol-terminal-server")))
  }

  @Test
  fun aSnapshotThatCannotBeReadLeavesTheProgramAndStartsAShell() {
    macOnly(NEEDS_TERMINAL_SERVER)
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
    val ready = CountDownLatch(1)
    host.prepare(setOf("a".repeat(32)), GridSize(80, 24)) { ready.countDown() }
    assertTrue(ready.await(10, TimeUnit.SECONDS))
    host.create(TerminalId(1), GridSize(80, 24), null, null, "a".repeat(32)) {}
    assertTrue(left)
    assertTrue(started)
    assertEquals(true, host.session(TerminalId(1)) != null)
    host.close(TerminalId(1))
  }

  @Test
  fun aTabWhoseTerminalWasNotPreparedStartsAShellWithoutAttaching() {
    macOnly(NEEDS_TERMINAL_SERVER)
    var attaches = 0
    var started = false
    val kept = object : KeptServer {
      override fun kept() = KeptTerminals.NONE

      override fun attach(live: String, size: GridSize, theme: Theme): KeptServer.Reattached? {
        attaches++
        return null
      }

      override fun keepOnQuit() = Unit

      override fun discard(lives: Set<String>) = Unit
    }
    val host = SessionHost(Theme.DEFAULT, kept) {
      started = true
      RemoteProcess(startServer(), listOf("/bin/sh", "-c", "sleep 1"), emptyMap())
    }
    host.create(TerminalId(1), GridSize(80, 24), null, null, "a".repeat(32)) {}
    assertEquals(0, attaches)
    assertTrue(started)
    host.close(TerminalId(1))
  }

  @Test
  fun anAttachThatThrowsStartsAShell() {
    macOnly(NEEDS_TERMINAL_SERVER)
    var started = false
    val kept = object : KeptServer {
      override fun kept() = KeptTerminals.NONE

      override fun attach(live: String, size: GridSize, theme: Theme): KeptServer.Reattached? = throw IllegalArgumentException("unexpected")

      override fun keepOnQuit() = Unit

      override fun discard(lives: Set<String>) = Unit
    }
    val host = SessionHost(Theme.DEFAULT, kept) {
      started = true
      RemoteProcess(startServer(), listOf("/bin/sh", "-c", "sleep 1"), emptyMap())
    }
    val ready = CountDownLatch(1)
    host.prepare(setOf("a".repeat(32)), GridSize(80, 24)) { ready.countDown() }
    assertTrue(ready.await(10, TimeUnit.SECONDS))
    host.create(TerminalId(1), GridSize(80, 24), null, null, "a".repeat(32)) {}
    assertTrue(started)
    host.close(TerminalId(1))
  }
}
