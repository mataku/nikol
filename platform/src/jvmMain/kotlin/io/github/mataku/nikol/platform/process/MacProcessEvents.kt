package io.github.mataku.nikol.platform.process

import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.foreign.ValueLayout.JAVA_SHORT

// struct kevent on arm64: ident (8), filter (2), flags (2), fflags (4), data (8), udata (8).
private const val KEVENT_SIZE = 32L
private const val FILTER_OFFSET = 8L
private const val FLAGS_OFFSET = 10L
private const val FFLAGS_OFFSET = 12L

private const val EVFILT_PROC: Short = -5
private const val EV_ADD = 0x0001
private const val EV_DELETE = 0x0002
private const val EV_CLEAR = 0x0020
private const val EV_ERROR = 0x4000

private const val NOTE_EXIT = 0x80000000.toInt()
private const val NOTE_EXEC = 0x20000000
private const val NOTE_SIGNAL = 0x08000000

private const val BATCH = 16

/** kqueue's process filter; one queue for every watched process, read by one thread. */
internal class MacProcessEvents : ProcessEvents {
  private val libc = linker.defaultLookup()
  private val kqueue = libc.function("kqueue", JAVA_INT)
  private val kevent = libc.function("kevent", JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
  private val queue = (kqueue.invoke() as Int).also { check(it >= 0) { "kqueue failed" } }
  private val events = Arena.ofAuto().allocate(KEVENT_SIZE * BATCH)

  override fun watch(pid: Int, changes: Set<ProcessChange>): Boolean = change(pid, EV_ADD or EV_CLEAR, flagsOf(changes))

  override fun forget(pid: Int) {
    change(pid, EV_DELETE, 0)
  }

  override fun next(): List<ProcessEvent> {
    while (true) {
      val count = kevent.invoke(queue, MemorySegment.NULL, 0, events, BATCH, MemorySegment.NULL) as Int
      if (count <= 0) continue
      val found = (0 until count).mapNotNull { index ->
        val event = events.asSlice(index * KEVENT_SIZE, KEVENT_SIZE)
        val flags = event.get(JAVA_SHORT, FLAGS_OFFSET).toInt()
        if (event.get(JAVA_SHORT, FILTER_OFFSET) != EVFILT_PROC || flags and EV_ERROR != 0) return@mapNotNull null
        ProcessEvent(event.get(JAVA_LONG, 0).toInt(), changesOf(event.get(JAVA_INT, FFLAGS_OFFSET)))
      }
      if (found.isNotEmpty()) return found
    }
  }

  private fun change(pid: Int, flags: Int, fflags: Int): Boolean = Arena.ofConfined().use { arena ->
    val change = arena.allocate(KEVENT_SIZE)
    change.set(JAVA_LONG, 0, pid.toLong())
    change.set(JAVA_SHORT, FILTER_OFFSET, EVFILT_PROC)
    change.set(JAVA_SHORT, FLAGS_OFFSET, flags.toShort())
    change.set(JAVA_INT, FFLAGS_OFFSET, fflags)
    (kevent.invoke(queue, change, 1, MemorySegment.NULL, 0, MemorySegment.NULL) as Int) >= 0
  }

  private fun flagsOf(changes: Set<ProcessChange>): Int = changes.fold(0) { flags, change ->
    flags or when (change) {
      ProcessChange.EXIT -> NOTE_EXIT
      ProcessChange.EXEC -> NOTE_EXEC
      ProcessChange.SIGNAL -> NOTE_SIGNAL
    }
  }

  private fun changesOf(fflags: Int): Set<ProcessChange> = buildSet {
    if (fflags and NOTE_EXIT != 0) add(ProcessChange.EXIT)
    if (fflags and NOTE_EXEC != 0) add(ProcessChange.EXEC)
    if (fflags and NOTE_SIGNAL != 0) add(ProcessChange.SIGNAL)
  }
}
