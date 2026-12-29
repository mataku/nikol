package io.github.mataku.nikol.app.lens

import io.github.mataku.nikol.terminal.runtime.process.Bell
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DockBadgesTest {
  private val shown = mutableListOf<String?>()
  private val closing = mutableListOf<AutoCloseable>()

  // Counts change on the badge's own single thread, without suspending, so that the badge reads each change in order and only once the change is complete.
  // Changed from the test thread, the badge would read them in parallel and could show any value in between.
  private val dock = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

  @AfterTest
  fun cleanUp() {
    closing.forEach { it.close() }
    dock.close()
  }

  private fun onDock(change: () -> Unit) = runBlocking(dock) { change() }

  private val recorded = Bell()

  private fun waitFor(condition: () -> Boolean) = assertTrue(recorded.await(10) { synchronized(shown) { condition() } }, "the dock showed ${shownSoFar()}")

  private fun shownSoFar() = synchronized(shown) { shown.toList() }

  private fun record(label: String?) {
    synchronized(shown) { shown += label }
    recorded.ring()
  }

  @Test
  fun theDockShowsTheSumOfEveryLensOnlyWhenItChanges() {
    val counts = MutableStateFlow(listOf(0, 2))
    closing += DockBadges(counts, { record(it) }, dock)
    waitFor { shown == listOf("2") }
    onDock { counts.value = listOf(3, 2) }
    waitFor { shown.size == 2 }
    onDock { counts.value = listOf(3, 0) }
    waitFor { shown.size == 3 }
    onDock { counts.value = listOf(0, 0) }
    waitFor { shown.size == 4 }
    onDock { counts.value = listOf(0) }
    onDock { counts.value = listOf(7) }
    waitFor { shown.size == 5 }
    assertEquals(listOf("2", "5", "3", null, "7"), shownSoFar())
  }

  @Test
  fun aSlowDockGetsOnlyTheLatestCount() {
    val counts = MutableStateFlow(listOf(1))
    val gate = CompletableDeferred<Unit>()
    val firstShowing = CompletableDeferred<Unit>()
    closing += DockBadges(counts, { label ->
      if (label == "1") {
        firstShowing.complete(Unit)
        gate.await()
      }
      record(label)
    }, dock)
    runBlocking { withTimeout(10_000) { firstShowing.await() } }
    onDock {
      for (n in 2..50) counts.value = listOf(n)
      gate.complete(Unit)
    }
    waitFor { shown.size == 2 }
    assertEquals(listOf("1", "50"), shownSoFar())
  }
}
