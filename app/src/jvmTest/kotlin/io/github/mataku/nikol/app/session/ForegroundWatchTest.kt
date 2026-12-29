package io.github.mataku.nikol.app.session

import io.github.mataku.nikol.platform.process.ProcessPlatform
import io.github.mataku.nikol.terminal.runtime.process.PtyProcess
import io.github.mataku.nikol.terminal.runtime.process.makeFifo
import io.github.mataku.nikol.terminal.runtime.process.releaseFifo
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import java.nio.file.Files
import io.github.mataku.nikol.terminal.runtime.process.shellEnvironment
import io.github.mataku.nikol.app.state.TerminalEvent
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.terminal.runtime.process.Foreground
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.process.TerminalProcess
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.protocol.FOREGROUND_MIN_GAP_MILLIS
import io.github.mataku.nikol.terminal.protocol.FOREGROUND_SETTLE_MILLIS
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.TimeUnit
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

// Real shells in real terminals, with no timer looking at the foreground: every change must come from an event.
class ForegroundWatchTest {
  private val id = TerminalId(1)
  private val changes = LinkedBlockingQueue<TerminalEvent.ForegroundChanged>()
  private val looks = AtomicInteger()
  private val host = SessionHost(Theme.DEFAULT, KeptServer.None, ForegroundWatch(ProcessPlatform.current.processEvents())) {
    // An interactive bash, so that each command runs in a process group of its own, as in the user's shell.
    val shell = PtyProcess(listOf("/bin/bash", "--norc", "--noprofile", "-i"), shellEnvironment(System.getenv(), "/bin/bash"))
    object : TerminalProcess by shell {
      override fun foreground(): Foreground? = shell.foreground().also { looks.incrementAndGet() }
    }
  }

  // Read by a program that must end without a key typed, which would make Nikol look by itself; a sleep could end before a loaded machine saw it start.
  private val end = Files.createTempDirectory("nikol-foreground").resolve("end").also(::makeFifo)

  @AfterTest
  fun close() {
    host.release(id)
    end.parent.deleteRecursively()
  }

  private fun type(text: String) = host.session(id)!!.input(text.toByteArray())

  // Changes in between are skipped: right after a fork the child is still a copy of the shell, and a look then sees it under the shell's name.
  private fun await(process: String, isShell: Boolean) {
    val wanted = TerminalEvent.ForegroundChanged(process, isShell)
    val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (true) {
      val left = until - System.nanoTime()
      val change = changes.poll(left.coerceAtLeast(0), TimeUnit.NANOSECONDS) ?: fail("$wanted did not come within 5 s")
      if (change == wanted) return
    }
  }

  // The Return that started the program also set looks for a moment later, and one of them would see the end without its event.
  // Nothing reports that the last of them is over, so this waits out the time they are set for; the program stays until it is released, however slow the machine.
  private fun endWithoutAKey() {
    @Suppress("SleepCall") Thread.sleep(FOREGROUND_SETTLE_MILLIS.last() + FOREGROUND_MIN_GAP_MILLIS)
    releaseFifo(end)
  }

  private fun start() {
    host.create(id, GridSize.DEFAULT, null, null) { if (it is TerminalEvent.ForegroundChanged) changes += it }
    await("bash", isShell = true)
  }

  @Test
  fun aProgramStartedFromTheShellAndItsEndAreSeen() {
    start()
    type("cat '$end'\r")
    await("cat", isShell = false)
    endWithoutAKey()
    await("bash", isShell = true)
  }

  @Test
  fun aProgramStoppedWithControlZGivesTheTerminalBackToTheShell() {
    start()
    type("sleep 30\r")
    await("sleep", isShell = false)
    type("\u001a")
    await("bash", isShell = true)
    type("kill %1\r")
  }

  @Test
  @EnabledOnOs(OS.MAC, disabledReason = "Linux tells no process that another replaced its program")
  fun aProgramThatReplacesItselfIsSeenUnderItsNewName() {
    start()
    // Not sh: macOS's /bin/sh hands itself to bash or dash, and shows under that name.
    type("perl -e 'select(undef, undef, undef, 0.3); exec \"cat\"'\r")
    await("perl", isShell = false)
    await("cat", isShell = false)
    type("\u0004")
    await("bash", isShell = true)
  }

  @Test
  @EnabledOnOs(OS.MAC, disabledReason = "Linux tells no process that a shell started a program, so one that starts later without a key typed is not seen")
  fun aLoopOfShortCommandsIsLookedAtAFewTimesASecondRatherThanForEachCommand() {
    start()
    val before = looks.get()
    val began = System.nanoTime()
    type("for i in \$(seq 300); do /usr/bin/true; done; sleep 30\r")
    await("sleep", isShell = false)
    val seconds = (System.nanoTime() - began) / 1e9
    val looked = looks.get() - before
    // Each event may also bring its two settling looks, which the gap does not hold back.
    assertTrue(looked <= 3 * (1 + seconds * 1000 / FOREGROUND_MIN_GAP_MILLIS), "$looked looks in $seconds s")
  }

  @Test
  fun aProgramInANestedShellIsSeenWhenItStartsAndEnds() {
    start()
    type("bash --norc --noprofile -i\r")
    await("bash", isShell = false)
    type("cat '$end'\r")
    await("cat", isShell = false)
    endWithoutAKey()
    await("bash", isShell = false)
    type("exit\r")
    await("bash", isShell = true)
  }
}
