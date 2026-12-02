@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.server

import io.github.mataku.nikol.terminalserver.EventLog
import io.github.mataku.nikol.terminalserver.RecordedEvent
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.posix.CLOCK_MONOTONIC
import platform.posix.clock_gettime
import platform.posix.timespec

// Enough for a long session of an agent's reports; the oldest go first, and the app is told, since a program decides how many it sends.
private const val MAX_EVENTS = 1024
private const val MAX_TEXT_BYTES = 512 * 1024

/** A terminal's events since it started, each with when it happened, for an app that comes back to it. */
class EventRecorder(private val now: () -> Long = ::monotonicMillis) {
  private val monitor = Monitor()
  private val events = ArrayDeque<Pair<Long, RecordedEvent>>()
  private var textBytes = 0
  private var cut = false
  private var lastForeground: Pair<String, Boolean>? = null

  fun status(status: RecordedStatus) = add(RecordedEvent.Status(0, status.state, status.kind, status.progress, status.id, status.app, status.title, status.message))

  fun prompt() = add(RecordedEvent.Prompt(0))

  fun foreground(process: String, isShell: Boolean) = monitor.locked {
    if (lastForeground == (process to isShell)) return@locked
    lastForeground = process to isShell
    addLocked(RecordedEvent.Foreground(0, process, isShell))
  }

  val foregroundIsShell: Boolean get() = monitor.locked { lastForeground?.second ?: true }

  fun log(): EventLog = monitor.locked {
    val at = now()
    EventLog(events.map { (time, event) -> event.aged(at - time) }, cut)
  }

  private fun add(event: RecordedEvent) = monitor.locked { addLocked(event) }

  private fun addLocked(event: RecordedEvent) {
    events.addLast(now() to event)
    textBytes += event.textBytes
    while (events.size > MAX_EVENTS || textBytes > MAX_TEXT_BYTES) {
      textBytes -= events.removeFirst().second.textBytes
      cut = true
    }
  }
}

private val RecordedEvent.textBytes: Int
  get() = when (this) {
    is RecordedEvent.Status -> id.length + app.length + title.length + message.length
    is RecordedEvent.Foreground -> process.length
    is RecordedEvent.Prompt -> 0
  }

private fun RecordedEvent.aged(age: Long): RecordedEvent = when (this) {
  is RecordedEvent.Status -> copy(ageMillis = age)
  is RecordedEvent.Prompt -> copy(ageMillis = age)
  is RecordedEvent.Foreground -> copy(ageMillis = age)
}

fun monotonicMillis(): Long = memScoped {
  val time = alloc<timespec>()
  clock_gettime(CLOCK_MONOTONIC.toUInt(), time.ptr)
  time.tv_sec * 1000 + time.tv_nsec / 1_000_000
}
