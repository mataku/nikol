@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.terminal.server

import io.github.mataku.nikol.terminal.protocol.EventLog
import io.github.mataku.nikol.terminal.protocol.RecordedEvent
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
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

  // The program in front where the log was cut, put back at its head: reports after it would otherwise come with no program to belong to.
  private var foregroundAtCut: Pair<Long, RecordedEvent>? = null

  fun status(status: RecordedStatus) = add(RecordedEvent.Status(0, status.state, status.kind, status.progress, status.id, status.app, status.title, status.message))

  fun prompt() = add(RecordedEvent.Prompt(0))

  fun detached() = add(RecordedEvent.Detached(0))

  fun foreground(process: String, isShell: Boolean) = monitor.locked {
    if (lastForeground == (process to isShell)) return@locked
    lastForeground = process to isShell
    addLocked(RecordedEvent.Foreground(0, process, isShell))
  }

  val foregroundIsShell: Boolean get() = monitor.locked { lastForeground?.second ?: true }

  fun log(): EventLog = monitor.locked {
    val at = now()
    val kept = listOfNotNull(foregroundAtCut.takeIf { cut }) + events
    EventLog(kept.map { (time, event) -> event.aged(at - time) }, cut)
  }

  private fun add(event: RecordedEvent) = monitor.locked { addLocked(event) }

  private fun addLocked(event: RecordedEvent) {
    events.addLast(now() to event)
    textBytes += event.textBytes
    while (events.size > MAX_EVENTS || textBytes > MAX_TEXT_BYTES) {
      val dropped = events.removeFirst()
      textBytes -= dropped.second.textBytes
      if (dropped.second is RecordedEvent.Foreground) foregroundAtCut = dropped
      cut = true
    }
  }
}

private val RecordedEvent.textBytes: Int
  get() = when (this) {
    is RecordedEvent.Status -> id.length + app.length + title.length + message.length
    is RecordedEvent.Foreground -> process.length
    is RecordedEvent.Prompt, is RecordedEvent.Detached -> 0
  }

private fun RecordedEvent.aged(age: Long): RecordedEvent = when (this) {
  is RecordedEvent.Status -> copy(ageMillis = age)
  is RecordedEvent.Prompt -> copy(ageMillis = age)
  is RecordedEvent.Foreground -> copy(ageMillis = age)
  is RecordedEvent.Detached -> copy(ageMillis = age)
}

fun monotonicMillis(): Long = memScoped {
  val time = alloc<timespec>()
  clock_gettime(CLOCK_MONOTONIC.convert(), time.ptr)
  time.tv_sec * 1000 + time.tv_nsec / 1_000_000
}
