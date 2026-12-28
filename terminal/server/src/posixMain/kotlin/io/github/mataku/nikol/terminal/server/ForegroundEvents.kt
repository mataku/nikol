package io.github.mataku.nikol.terminal.server

import io.github.mataku.nikol.terminal.protocol.FOREGROUND_FALLBACK_MILLIS
import io.github.mataku.nikol.terminal.protocol.FOREGROUND_SETTLE_MILLIS
import io.github.mataku.nikol.terminal.protocol.lookTimes
import io.github.mataku.nikol.terminal.protocol.needsFallback
import kotlin.time.TimeSource

// The shell's start must be looked at within a second, as the app does when it is open (TerminalSession.rememberShell).
private const val FIRST_LOOK_MILLIS = 1000L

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
  private val processes = ProcessQueue()
  private val start = TimeSource.Monotonic.markNow()

  private fun now(): Long = start.elapsedNow().inWholeMilliseconds

  fun start(): Boolean {
    if (!processes.open()) return false
    return startThread { loop() }
  }

  fun add(terminal: PtyTerminal) {
    monitor.locked { watched[terminal] = Watched().also { it.due = settled(it, FOREGROUND_SETTLE_MILLIS + FIRST_LOOK_MILLIS) } }
    processes.wake()
  }

  fun remove(terminal: PtyTerminal) = monitor.locked {
    val gone = watched.remove(terminal) ?: return@locked
    listOfNotNull(gone.shell, gone.leader).forEach(::forget)
  }

  fun changed(terminal: PtyTerminal) {
    monitor.locked { watched[terminal]?.let { it.due = settled(it, FOREGROUND_SETTLE_MILLIS) } }
    processes.wake()
  }

  private fun settled(found: Watched, delays: List<Long>): List<Long> = lookTimes(now(), found.lastLook, delays)

  private fun loop() {
    while (true) {
      // Caught for each round: the thread ends with an exception, and every kept tab would stop following its foreground program.
      try {
        round()
      } catch (e: Throwable) {
        ServerLog.write("cannot follow the foreground programs: $e")
      }
    }
  }

  private fun round() {
    val wait = monitor.locked { nextDue()?.let { (it - now()).coerceAtLeast(0) } }
    processes.await(wait, ::heard)
    lookAtDue()
  }

  private fun nextDue(): Long? = watched.values.flatMap { listOfNotNull(it.due.firstOrNull(), it.fallbackAt) }.minOrNull()

  private fun heard(pid: Int, ended: Boolean) = monitor.locked {
    val terminal = owners[pid] ?: return@locked
    val found = watched[terminal] ?: return@locked
    if (ended) {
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
      found.shell = shell?.takeIf { watch(it, terminal, processes::watchShell) }
    }
    val (group, isShell) = current ?: (null to true)
    val leader = group?.takeIf { !isShell }
    if (group != null && group != found.exitedLeader) found.exitedLeader = null
    if (leader != found.leader && leader != found.exitedLeader) {
      found.leader?.let(::forget)
      found.leader = leader?.takeIf { watch(it, terminal, processes::watchProgram) }
      // Gone before it could be watched while its group is still in front, as when a pipeline's first program ends first.
      if (leader != null && found.leader == null) found.exitedLeader = leader
    }
    val falling = needsFallback(found.exitedLeader, group, isShell)
    if (!falling) found.fallbackAt = null else if (found.fallbackAt == null) found.fallbackAt = now() + FOREGROUND_FALLBACK_MILLIS
  }

  // Call with monitor held.
  private fun watch(pid: Int, terminal: PtyTerminal, watch: (Int) -> Boolean): Boolean {
    if (!watch(pid)) return false
    owners[pid] = terminal
    return true
  }

  // Call with monitor held.
  private fun forget(pid: Int) {
    owners.remove(pid)
    processes.forget(pid)
  }
}
