package io.github.mataku.nikol.lens.runtime

import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Wakes a test that waits for a condition each time a callback says something changed, rather than checking it again on a timer. */
class Changes {
  private val lock = ReentrantLock()
  private val signal = lock.newCondition()

  fun changed() = lock.withLock { signal.signalAll() }

  fun await(millis: Long = 10_000, condition: () -> Boolean) {
    var left = TimeUnit.MILLISECONDS.toNanos(millis)
    lock.withLock {
      while (!condition()) {
        if (left <= 0) throw AssertionError("the condition did not hold within $millis ms")
        left = signal.awaitNanos(left)
      }
    }
  }
}
