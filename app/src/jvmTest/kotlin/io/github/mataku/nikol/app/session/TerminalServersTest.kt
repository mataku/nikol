package io.github.mataku.nikol.app.session

import io.github.mataku.nikol.app.state.KeptTerminals
import io.github.mataku.nikol.app.state.TerminalEvent
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.process.AwaitedOutput
import io.github.mataku.nikol.terminal.runtime.process.TerminalProcess
import io.github.mataku.nikol.terminal.runtime.process.awaitGone
import io.github.mataku.nikol.terminal.runtime.process.shellEnvironment
import io.github.mataku.nikol.terminal.runtime.server.RemoteProcess
import io.github.mataku.nikol.terminal.runtime.server.ServerLookup
import io.github.mataku.nikol.terminal.runtime.server.TerminalServerClient
import io.github.mataku.nikol.terminal.runtime.server.serverFolder
import io.github.mataku.nikol.terminal.runtime.server.startServer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.io.path.deleteRecursively
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TerminalServersTest {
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

  @Test
  fun aTabConnectsAgainWithItsScreenTitleAndPastEvents() {
    val folder = serverFolder()
    val first = startServer(folder)
    var second: TerminalServerClient? = null
    try {
      val process = RemoteProcess(first, listOf("/bin/sh", "-c", "printf '\\033]2;kept title\\007'; echo on screen; sleep 30"), shellEnvironment(System.getenv(), "/bin/sh"))
      val output = AwaitedOutput()
      process.start(
        GridSize(80, 24),
        object : TerminalProcess.Listener {
          override fun onOutput(buffer: ByteArray, length: Int) = output.write(buffer, length)

          override fun onExit(code: Int) = Unit
        },
      )
      assertTrue(output.await(10) { "on screen" in it })
      val live = checkNotNull(process.liveId())
      first.keep(true)
      first.hangUp()
      // The server tells no one when it has seen the last app leave. Five times the app's pauses, for a loaded machine.
      @Suppress("SleepCall") val pause: (Long) -> Unit = { Thread.sleep(5 * it) }
      val again = assertNotNull(ServerLookup(find = { TerminalServerClient.find(folder.path) }, start = { error("no new server") }, pause = pause).current())
      second = again
      val kept = object : KeptServer {
        override fun kept() = KeptTerminals(again.welcome.running.mapTo(HashSet()) { it.live }, emptyMap())

        override fun attach(live: String, size: GridSize, theme: Theme) = reattach(again, live, size, theme)

        override fun keepOnQuit() = again.keep(true)

        override fun discard(lives: Set<String>) = lives.forEach(again::discard)
      }
      val events = LinkedBlockingQueue<TerminalEvent>()
      val host = SessionHost(Theme.DEFAULT, kept) { error("no new shell") }
      val ready = CountDownLatch(1)
      host.prepare(setOf(live), GridSize(80, 24)) { ready.countDown() }
      assertTrue(ready.await(10, TimeUnit.SECONDS))
      host.create(TerminalId(1), GridSize(80, 24), null, null, live) { events += it }
      assertTrue(events.poll(5, TimeUnit.SECONDS) is TerminalEvent.Replayed)
      assertEquals(TerminalEvent.TitleChanged("kept title"), events.poll(5, TimeUnit.SECONDS))
      val session = checkNotNull(host.session(TerminalId(1)))
      assertEquals(live, session.probe().live)
      host.close(TerminalId(1))
    } finally {
      // The last is for a server that a failure between the two connections left without an app.
      listOf({ first }, { second }, { TerminalServerClient.connect(folder.path) }).forEach { client ->
        client()?.let {
          it.shutDown()
          it.hangUp()
        }
      }
      assertTrue(awaitGone(checkNotNull(first.serverPid).toLong()), "the terminal server outlived the test")
      folder.toPath().deleteRecursively()
    }
  }
}
