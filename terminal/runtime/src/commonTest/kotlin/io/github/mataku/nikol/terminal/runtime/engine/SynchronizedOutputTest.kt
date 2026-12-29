package io.github.mataku.nikol.terminal.runtime.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SynchronizedOutputTest {
  private val second = 1_000_000_000L
  private val sync = SynchronizedOutput(timeoutNanos = second)

  @Test
  fun outputOutsideAnUpdateIsShownAtOnce() {
    assertTrue(sync.output(syncing = false, now = 0))
    assertNull(sync.deadline)
  }

  @Test
  fun outputInsideAnUpdateWaitsForItsEnd() {
    assertFalse(sync.output(syncing = true, now = 0))
    assertFalse(sync.output(syncing = true, now = second / 2))
    assertTrue(sync.output(syncing = false, now = second / 2 + 1))
    assertNull(sync.deadline)
  }

  @Test
  fun anUpdateThatNeverEndsIsShownAfterTheTimeout() {
    sync.output(syncing = true, now = 10)
    assertEquals(10 + second, sync.deadline)
    assertTrue(sync.output(syncing = true, now = 10 + second))
  }

  @Test
  fun theTimeoutCountsFromTheStartOfEachUpdate() {
    sync.output(syncing = true, now = 0)
    sync.output(syncing = false, now = 100)
    assertFalse(sync.output(syncing = true, now = second))
    assertEquals(2 * second, sync.deadline)
  }
}
