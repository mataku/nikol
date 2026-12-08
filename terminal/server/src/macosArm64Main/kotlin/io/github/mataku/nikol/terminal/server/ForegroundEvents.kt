@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.terminal.server

import io.github.mataku.nikol.terminal.protocol.FOREGROUND_FALLBACK_MILLIS
import io.github.mataku.nikol.terminal.protocol.FOREGROUND_SETTLE_MILLIS
import io.github.mataku.nikol.terminal.protocol.lookTimes
import io.github.mataku.nikol.terminal.protocol.needsFallback
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
import kotlin.time.TimeSource
import platform.darwin.EVFILT_PROC
import platform.darwin.EVFILT_USER
import platform.darwin.EV_ADD
import platform.darwin.EV_CLEAR
import platform.darwin.EV_DELETE
import platform.darwin.EV_ERROR
import platform.darwin.NOTE_EXEC
import platform.darwin.NOTE_EXIT
import platform.darwin.NOTE_SIGNAL
import platform.darwin.NOTE_TRIGGER
import platform.darwin.kevent
import platform.darwin.kqueue
import platform.posix.timespec

private const val BATCH = 16
private const val WAKE = 0
private const val MILLIS_PER_SECOND = 1000L
private const val NANOS_PER_MILLI = 1_000_000L

// The shell's start must be looked at within a second, as the app does when it is open (TerminalSession.rememberShell).
private const val FIRST_LOOK_MILLIS = 1000L

private val SHELL_NOTES: UInt = NOTE_SIGNAL.toUInt() or NOTE_EXIT
private val PROGRAM_NOTES: UInt = NOTE_EXIT or NOTE_EXEC.toUInt()

// Not on a timer, which would wake for every terminal every second while nothing changes; the app's ForegroundWatch follows the same events.
class ForegroundEvents {
  private class Watched {
    var due: List<Long> = emptyList()
    var fallbackAt: Long? = null
    var shell: Int? = null
    var leader: Int? = null
    var exitedLeader: Int? = null
    var lastLook: Long? = null
  }

  private val monitor = Monitor()
  private val watched = HashMap<PtyTerminal, Watched>()
  private val owners = HashMap<Int, PtyTerminal>()
  private val queue = kqueue()
  private val start = TimeSource.Monotonic.markNow()

  private fun now(): Long = start.elapsedNow().inWholeMilliseconds

  fun start(): Boolean {
    if (queue < 0 || !change(WAKE, EVFILT_USER, EV_ADD or EV_CLEAR, 0u)) return false
    return startThread { loop() }
  }

  fun add(terminal: PtyTerminal) {
    monitor.locked { watched[terminal] = Watched().also { it.due = settled(it, FOREGROUND_SETTLE_MILLIS + FIRST_LOOK_MILLIS) } }
    wake()
  }

  fun remove(terminal: PtyTerminal) = monitor.locked {
    val gone = watched.remove(terminal) ?: return@locked
    listOfNotNull(gone.shell, gone.leader).forEach(::forget)
  }

  fun changed(terminal: PtyTerminal) {
    monitor.locked { watched[terminal]?.let { it.due = settled(it, FOREGROUND_SETTLE_MILLIS) } }
    wake()
  }

  private fun settled(found: Watched, delays: List<Long>): List<Long> = lookTimes(now(), found.lastLook, delays)

  private fun wake() {
    change(WAKE, EVFILT_USER, 0, NOTE_TRIGGER.toUInt())
  }

  private fun loop() {
    val events = nativeHeap.allocArray<kevent>(BATCH)
    while (true) {
      // Caught for each round: the thread ends with an exception, and every kept tab would stop following its foreground program.
      try {
        round(events)
      } catch (e: Throwable) {
        ServerLog.write("cannot follow the foreground programs: $e")
      }
    }
  }

  private fun round(events: CPointer<kevent>) {
    val wait = monitor.locked { nextDue()?.let { (it - now()).coerceAtLeast(0) } }
    val count = memScoped {
      val timeout = wait?.let { millis ->
        alloc<timespec>().also {
          it.tv_sec = (millis / MILLIS_PER_SECOND).convert()
          it.tv_nsec = (millis % MILLIS_PER_SECOND * NANOS_PER_MILLI).convert()
        }
      }
      kevent(queue, null, 0, events, BATCH, timeout?.ptr)
    }
    for (i in 0 until count) {
      val event = events[i]
      if (event.filter.toInt() != EVFILT_PROC || event.flags.toInt() and EV_ERROR != 0) continue
      heard(event.ident.toInt(), event.fflags)
    }
    lookAtDue()
  }

  private fun nextDue(): Long? = watched.values.flatMap { listOfNotNull(it.due.firstOrNull(), it.fallbackAt) }.minOrNull()

  private fun heard(pid: Int, notes: UInt) = monitor.locked {
    val terminal = owners[pid] ?: return@locked
    val found = watched[terminal] ?: return@locked
    if (notes and NOTE_EXIT != 0u) {
      owners.remove(pid)
      if (pid == found.leader) {
        found.leader = null
        found.exitedLeader = pid
      }
      if (pid == found.shell) found.shell = null
    }
    found.due = settled(found, FOREGROUND_SETTLE_MILLIS)
  }

  private fun lookAtDue() {
    val at = now()
    val due = monitor.locked {
      watched.filter { (_, found) ->
        val looks = found.due.firstOrNull()?.let { it <= at } == true
        if (looks) found.due = found.due.drop(1).filter { it > at }
        val falls = found.fallbackAt?.let { it <= at } == true
        if (falls) found.fallbackAt = at + FOREGROUND_FALLBACK_MILLIS
        if (looks || falls) found.lastLook = at
        looks || falls
      }.keys.toList()
    }
    // Outside the lock: a look asks the system for the program's name.
    due.forEach { terminal -> follow(terminal, terminal.watchForeground()) }
  }

  private fun follow(terminal: PtyTerminal, current: Pair<Int, Boolean>?) = monitor.locked {
    val found = watched[terminal] ?: return@locked
    val shell = terminal.processId.takeIf { it > 0 }
    if (shell != found.shell) {
      found.shell?.let(::forget)
      found.shell = shell?.takeIf { watch(it, terminal, SHELL_NOTES) }
    }
    val (group, isShell) = current ?: (null to true)
    val leader = group?.takeIf { !isShell }
    if (group != null && group != found.exitedLeader) found.exitedLeader = null
    if (leader != found.leader && leader != found.exitedLeader) {
      found.leader?.let(::forget)
      found.leader = leader?.takeIf { watch(it, terminal, PROGRAM_NOTES) }
      // Gone before it could be watched while its group is still in front, as when a pipeline's first program ends first.
      if (leader != null && found.leader == null) found.exitedLeader = leader
    }
    val falling = needsFallback(found.exitedLeader, group, isShell)
    if (!falling) found.fallbackAt = null else if (found.fallbackAt == null) found.fallbackAt = now() + FOREGROUND_FALLBACK_MILLIS
  }

  // Call with monitor held.
  private fun watch(pid: Int, terminal: PtyTerminal, notes: UInt): Boolean {
    if (!change(pid, EVFILT_PROC, EV_ADD or EV_CLEAR, notes)) return false
    owners[pid] = terminal
    return true
  }

  // Call with monitor held.
  private fun forget(pid: Int) {
    owners.remove(pid)
    change(pid, EVFILT_PROC, EV_DELETE, 0u)
  }

  private fun change(ident: Int, filter: Int, flags: Int, fflags: UInt): Boolean = memScoped {
    val change = alloc<kevent>()
    change.ident = ident.convert()
    change.filter = filter.convert()
    change.flags = flags.convert()
    change.fflags = fflags.convert()
    kevent(queue, change.ptr, 1, null, 0, null) >= 0
  }
}
