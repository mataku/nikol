package io.github.mataku.nikol.run

import kotlin.time.TimeSource

object MonotonicClock {
  private val start = TimeSource.Monotonic.markNow()

  fun millis(): Long = start.elapsedNow().inWholeMilliseconds
}
