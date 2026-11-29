package io.github.mataku.nikol.mod

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class DockBadgesTest {
  private val shown = mutableListOf<String?>()
  private val closing = mutableListOf<AutoCloseable>()

  @AfterTest
  fun cleanUp() = closing.forEach { it.close() }

  private fun waitFor(condition: () -> Boolean) = runBlocking { withTimeout(10_000) { while (!synchronized(shown) { condition() }) kotlinx.coroutines.delay(10) } }

  @Test
  fun theDockShowsTheSumOfEveryModOnlyWhenItChanges() {
    val right = MutableStateFlow(0)
    val sides = MutableStateFlow(listOf(2))
    closing += DockBadges(combine(right, sides) { r, s -> listOf(r) + s }) { synchronized(shown) { shown += it } }
    waitFor { shown == listOf("2") }
    right.value = 3
    waitFor { shown.last() == "5" }
    sides.value = listOf(0)
    waitFor { shown.last() == "3" }
    right.value = 0
    waitFor { shown.last() == null }
    sides.value = emptyList()
    right.value = 0
    Thread.sleep(100)
    assertEquals(listOf("2", "5", "3", null), synchronized(shown) { shown.toList() })
  }

  @Test
  fun aSlowDockGetsOnlyTheLatestCount() {
    val counts = MutableStateFlow(listOf(1))
    val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
    val firstShowing = kotlinx.coroutines.CompletableDeferred<Unit>()
    closing += DockBadges(counts) { label ->
      if (label == "1") {
        firstShowing.complete(Unit)
        gate.await()
      }
      synchronized(shown) { shown += label }
    }
    runBlocking { withTimeout(10_000) { firstShowing.await() } }
    for (n in 2..50) counts.value = listOf(n)
    gate.complete(Unit)
    waitFor { shown.lastOrNull() == "50" }
    Thread.sleep(100)
    assertEquals(listOf("1", "50"), synchronized(shown) { shown.toList() })
  }
}
