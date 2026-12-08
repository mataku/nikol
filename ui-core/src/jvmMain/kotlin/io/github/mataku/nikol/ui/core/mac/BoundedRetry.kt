package io.github.mataku.nikol.ui.core.mac

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Runs [attempt] until it reports success or [maxTries] attempts failed, with one chain of attempts at a time however often it is started.
 * A start that comes while a chain runs is kept and runs once that chain ends, since what the chain found may already be out of date.
 */
internal class BoundedRetry(private val maxTries: Int, private val later: (() -> Unit) -> Unit, private val attempt: () -> Unit) {
  private val tries = AtomicInteger()
  private val running = AtomicBoolean()
  private val wanted = AtomicBoolean()

  fun start() {
    wanted.set(true)
    begin()
  }

  /** Called by the attempt with its outcome; an attempt that failed for good reports true, so that the chain ends. */
  fun finished(done: Boolean) {
    if (!done && tries.incrementAndGet() < maxTries) {
      later(::tryOnce)
      return
    }
    running.set(false)
    begin()
  }

  private fun begin() {
    if (!wanted.get() || !running.compareAndSet(false, true)) return
    wanted.set(false)
    tries.set(0)
    tryOnce()
  }

  // A chain left running after a throw would refuse every later start.
  private fun tryOnce() {
    try {
      attempt()
    } catch (e: Exception) {
      System.err.println("nikol: a retried call failed: $e")
      finished(true)
    }
  }
}
