package io.github.mataku.nikol.app.session

import io.github.mataku.nikol.platform.process.ProcessChange
import io.github.mataku.nikol.platform.process.ProcessEvent
import io.github.mataku.nikol.platform.process.ProcessEvents
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.terminal.runtime.process.Foreground
import io.github.mataku.nikol.terminal.protocol.FOREGROUND_FALLBACK_MILLIS
import io.github.mataku.nikol.terminal.protocol.FOREGROUND_SETTLE_MILLIS
import io.github.mataku.nikol.terminal.protocol.lookTimes
import io.github.mataku.nikol.terminal.protocol.needsFallback
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit.MILLISECONDS
import kotlin.concurrent.thread

private val SHELL_CHANGES = setOf(ProcessChange.SIGNAL, ProcessChange.EXIT)
private val PROGRAM_CHANGES = setOf(ProcessChange.EXIT, ProcessChange.EXEC)

// A shell starting on a busy server may not have its id yet at the last settling look, and the shell's start time must be taken within a second of its start (TerminalSession.rememberShell).
private const val FIRST_LOOK_MILLIS = 1000L

// Not on each chunk of output, as a program that prints nothing, such as sleep, would keep the old name; and not on a timer, which wakes for every terminal every second while nothing changes.
class ForegroundWatch(private val events: ProcessEvents?) {
  private class Watched(val session: TerminalSession) {
    var looks: List<ScheduledFuture<*>> = emptyList()
    var fallback: ScheduledFuture<*>? = null
    var shell: Int? = null
    var leader: Int? = null
    var exitedLeader: Int? = null
    var lastLook: Long? = null
  }

  // checkForeground must be called from one thread at a time, so every look and the state behind it stay on this one.
  private val looker = ScheduledThreadPoolExecutor(1) { Thread(it, "foreground-watch").apply { isDaemon = true } }.apply {
    // Each event replaces the looks it finds waiting, and a shell running a loop signals hundreds of times a second.
    removeOnCancelPolicy = true
  }
  private val watched = HashMap<TerminalId, Watched>()
  private val owners = ConcurrentHashMap<Int, TerminalId>()

  init {
    if (events == null) {
      looker.scheduleWithFixedDelay({ watched.keys.toList().forEach(::look) }, FOREGROUND_FALLBACK_MILLIS, FOREGROUND_FALLBACK_MILLIS, MILLISECONDS)
    } else {
      thread(name = "process-events", isDaemon = true) {
        // Caught for each round: the thread ends with an exception, and every tab would stop following its foreground program.
        while (true) {
          try {
            events.next().forEach(::heard)
          } catch (e: RuntimeException) {
            System.err.println("nikol: cannot read process events: $e")
          }
        }
      }
    }
  }

  fun add(id: TerminalId, session: TerminalSession) = looker.execute {
    watched[id] = Watched(session)
    settle(id, FOREGROUND_SETTLE_MILLIS + FIRST_LOOK_MILLIS)
  }

  fun remove(id: TerminalId) = looker.execute {
    val gone = watched.remove(id) ?: return@execute
    gone.looks.forEach { it.cancel(false) }
    gone.fallback?.cancel(false)
    listOfNotNull(gone.shell, gone.leader).forEach(::forget)
  }

  fun changed(id: TerminalId) = looker.execute { settle(id, FOREGROUND_SETTLE_MILLIS) }

  private fun heard(event: ProcessEvent) {
    val id = owners[event.pid] ?: return
    looker.execute {
      val terminal = watched[id] ?: return@execute
      if (ProcessChange.EXIT in event.changes) {
        owners.remove(event.pid)
        if (event.pid == terminal.leader) {
          terminal.leader = null
          terminal.exitedLeader = event.pid
        }
        if (event.pid == terminal.shell) terminal.shell = null
      }
      settle(id, FOREGROUND_SETTLE_MILLIS)
    }
  }

  private fun settle(id: TerminalId, delays: List<Long>) {
    val terminal = watched[id] ?: return
    terminal.looks.forEach { it.cancel(false) }
    val now = millis()
    terminal.looks = lookTimes(now, terminal.lastLook, delays).map { looker.schedule({ look(id) }, it - now, MILLISECONDS) }
  }

  // Caught here: a look that throws would end the fixed-delay fallback for good, and the fallback would never be set again.
  private fun look(id: TerminalId) {
    val terminal = watched[id] ?: return
    terminal.lastLook = millis()
    try {
      val current = terminal.session.checkForeground()
      if (events != null) follow(id, terminal, current)
    } catch (e: RuntimeException) {
      System.err.println("nikol: cannot look at the foreground program: $e")
    }
  }

  private fun millis(): Long = System.nanoTime() / 1_000_000

  private fun follow(id: TerminalId, terminal: Watched, current: Foreground?) {
    val shell = terminal.session.shellProcessId()
    if (shell != terminal.shell) {
      terminal.shell?.let(::forget)
      terminal.shell = shell?.takeIf { watch(it, id, SHELL_CHANGES) }
    }
    val leader = current?.group?.takeIf { !current.isShell }
    if (current != null && current.group != terminal.exitedLeader) terminal.exitedLeader = null
    if (leader != terminal.leader && leader != terminal.exitedLeader) {
      terminal.leader?.let(::forget)
      terminal.leader = leader?.takeIf { watch(it, id, PROGRAM_CHANGES) }
      // Gone before it could be watched while its group is still in front: its group outlives it, as when a pipeline's first program ends first.
      if (leader != null && terminal.leader == null) terminal.exitedLeader = leader
    }
    val falling = needsFallback(terminal.exitedLeader, current?.group, current?.isShell ?: true)
    if (falling && terminal.fallback == null) {
      terminal.fallback = looker.scheduleWithFixedDelay({ look(id) }, FOREGROUND_FALLBACK_MILLIS, FOREGROUND_FALLBACK_MILLIS, MILLISECONDS)
    } else if (!falling) {
      terminal.fallback?.cancel(false)
      terminal.fallback = null
    }
  }

  private fun watch(pid: Int, id: TerminalId, changes: Set<ProcessChange>): Boolean {
    owners[pid] = id
    if (events!!.watch(pid, changes)) return true
    owners.remove(pid)
    return false
  }

  private fun forget(pid: Int) {
    owners.remove(pid)
    events?.forget(pid)
  }
}
