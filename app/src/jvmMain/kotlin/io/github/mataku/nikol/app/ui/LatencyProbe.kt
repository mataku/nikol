package io.github.mataku.nikol.app.ui

import java.awt.EventQueue
import java.awt.Window
import java.awt.event.KeyEvent
import java.io.File
import kotlin.concurrent.thread
import kotlin.random.Random

private const val KEYS = 400

class LatencyProbe private constructor(private val result: File) {
  private val latencies = ArrayList<Long>()
  private val frames = ArrayList<Long>()
  private var keyAt = 0L
  private var echoed = false

  fun keyArrived() {
    keyAt = System.nanoTime()
    echoed = false
  }

  fun frameRead(startedAt: Long, changedRows: Int) {
    frames += startedAt
    if (keyAt != 0L && startedAt > keyAt && changedRows > 0) echoed = true
  }

  fun drawn() {
    if (keyAt == 0L || !echoed) return
    latencies += System.nanoTime() - keyAt
    keyAt = 0L
  }

  // Not polls: the probe waits for the window to settle and then types at a person's pace, so the pauses are what it measures under.
  fun run(window: Window, onDone: () -> Unit) = thread(name = "latency-probe", isDaemon = true) {
    @Suppress("SleepCall") Thread.sleep(3000)
    val random = Random(1)
    repeat(KEYS) { i ->
      EventQueue.invokeLater { pressKey(window, i % 26) }
      @Suppress("SleepCall") Thread.sleep(60L + random.nextLong(40))
    }
    EventQueue.invokeLater {
      result.writeText("key to drawn ${summary(latencies)}\nframe gap ${summary(frames.zipWithNext { a, b -> b - a })}\n")
      onDone()
    }
  }

  private fun pressKey(window: Window, letter: Int) {
    val target = window.mostRecentFocusOwner ?: window
    val char = 'a' + letter
    val code = KeyEvent.VK_A + letter
    val now = System.currentTimeMillis()
    target.dispatchEvent(KeyEvent(target, KeyEvent.KEY_PRESSED, now, 0, code, char))
    target.dispatchEvent(KeyEvent(target, KeyEvent.KEY_TYPED, now, 0, KeyEvent.VK_UNDEFINED, char))
    target.dispatchEvent(KeyEvent(target, KeyEvent.KEY_RELEASED, now, 0, code, char))
  }

  private fun summary(values: List<Long>): String {
    if (values.isEmpty()) return "n=0"
    val sorted = values.sorted()
    fun at(q: Double) = sorted[((sorted.size - 1) * q).toInt()] / 1e6
    return "n=%d p50=%.2fms p95=%.2fms p99=%.2fms max=%.2fms".format(sorted.size, at(0.5), at(0.95), at(0.99), sorted.last() / 1e6)
  }

  companion object {
    fun fromEnvironment(): LatencyProbe? = System.getenv("NIKOL_PROBE")?.let { LatencyProbe(File(it)) }
  }
}
