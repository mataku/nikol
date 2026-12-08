package io.github.mataku.nikol.platform.process

import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MacProcessEventsTest {
  private val events = ProcessPlatform.current.processEvents()!!

  private fun nextEvents() = CompletableFuture.supplyAsync { events.next() }

  @Test
  fun anExitOfAProcessThatIsNotOursIsReported() {
    // Started through sh and left behind, so that its parent is not this JVM.
    val shell = ProcessBuilder("sh", "-c", "sleep 30 >/dev/null 2>&1 & echo \$!").start()
    val pid = shell.inputReader().readLine().trim().toInt()
    shell.waitFor(5, TimeUnit.SECONDS)
    assertTrue(events.watch(pid, setOf(ProcessChange.EXIT)))
    val next = nextEvents()
    ProcessHandle.of(pid.toLong()).ifPresent { it.destroy() }
    val event = next.get(5, TimeUnit.SECONDS).single()
    assertEquals(pid, event.pid)
    assertTrue(ProcessChange.EXIT in event.changes)
  }

  @Test
  fun aParentHearsOfItsChildThroughItsSignals() {
    val parent = ProcessBuilder("sh", "-c", "read line; sleep 0; read line").start()
    val pid = parent.pid().toInt()
    assertTrue(events.watch(pid, setOf(ProcessChange.SIGNAL, ProcessChange.EXIT)))
    val next = nextEvents()
    parent.outputWriter().apply { write("go\n"); flush() }
    val event = next.get(5, TimeUnit.SECONDS).first { it.pid == pid }
    assertTrue(ProcessChange.SIGNAL in event.changes)
    parent.destroy()
  }

  @Test
  fun aProcessThatIsGoneCannotBeWatched() {
    val gone = ProcessBuilder("true").start().also { it.waitFor(5, TimeUnit.SECONDS) }
    assertFalse(events.watch(gone.pid().toInt(), setOf(ProcessChange.EXIT)))
  }
}
