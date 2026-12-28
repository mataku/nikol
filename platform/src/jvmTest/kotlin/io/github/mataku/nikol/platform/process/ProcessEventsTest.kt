package io.github.mataku.nikol.platform.process

import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProcessEventsTest {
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
  @EnabledOnOs(OS.MAC, disabledReason = "Linux tells no process of another's signals")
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
  fun aForgottenProcessIsNotReported() {
    val forgotten = ProcessBuilder("sleep", "30").start()
    val watched = ProcessBuilder("sleep", "30").start()
    val exit = setOf(ProcessChange.EXIT)
    assertTrue(events.watch(forgotten.pid().toInt(), exit))
    assertTrue(events.watch(watched.pid().toInt(), exit))
    events.forget(forgotten.pid().toInt())
    forgotten.destroy()
    forgotten.waitFor(5, TimeUnit.SECONDS)
    val next = nextEvents()
    watched.destroy()
    assertEquals(listOf(watched.pid().toInt()), next.get(5, TimeUnit.SECONDS).map { it.pid })
  }

  @Test
  fun aProcessWatchedAgainIsReportedOnce() {
    val again = ProcessBuilder("sleep", "30").start()
    val other = ProcessBuilder("sleep", "30").start()
    val exit = setOf(ProcessChange.EXIT)
    repeat(2) { assertTrue(events.watch(again.pid().toInt(), exit)) }
    events.forget(again.pid().toInt())
    assertTrue(events.watch(again.pid().toInt(), exit))
    assertTrue(events.watch(other.pid().toInt(), exit))
    val first = nextEvents()
    again.destroy()
    assertEquals(listOf(again.pid().toInt()), first.get(5, TimeUnit.SECONDS).map { it.pid })
    val second = nextEvents()
    other.destroy()
    assertEquals(listOf(other.pid().toInt()), second.get(5, TimeUnit.SECONDS).map { it.pid })
  }

  @Test
  fun aProcessThatIsGoneCannotBeWatched() {
    val gone = ProcessBuilder("true").start().also { it.waitFor(5, TimeUnit.SECONDS) }
    assertFalse(events.watch(gone.pid().toInt(), setOf(ProcessChange.EXIT)))
  }
}
