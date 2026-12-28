@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.terminal.server

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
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

private val SHELL_NOTES: UInt = NOTE_SIGNAL.toUInt() or NOTE_EXIT
private val PROGRAM_NOTES: UInt = NOTE_EXIT or NOTE_EXEC.toUInt()

/** What the shells and programs of the terminals do, through kqueue. [await] is for one thread; the rest may be called from any. */
internal class ProcessQueue {
  private val queue = kqueue()
  private val events = nativeHeap.allocArray<kevent>(BATCH)

  /** False when there is no queue to be had. */
  fun open(): Boolean = queue >= 0 && change(WAKE, EVFILT_USER, EV_ADD or EV_CLEAR, 0u)

  /** Reports the signals of the shell [pid], which tell of its programs' ends, and its own end; false when it is gone. */
  fun watchShell(pid: Int): Boolean = change(pid, EVFILT_PROC, EV_ADD or EV_CLEAR, SHELL_NOTES)

  /** Reports when the program [pid] ends or replaces itself with another; false when it is gone. */
  fun watchProgram(pid: Int): Boolean = change(pid, EVFILT_PROC, EV_ADD or EV_CLEAR, PROGRAM_NOTES)

  fun forget(pid: Int) {
    change(pid, EVFILT_PROC, EV_DELETE, 0u)
  }

  /** Makes [await] return. */
  fun wake() {
    change(WAKE, EVFILT_USER, 0, NOTE_TRIGGER.toUInt())
  }

  /** Waits until a watched process does something, [wake] is called or [millis] pass, for ever when null, and gives what happened to [heard]. */
  fun await(millis: Long?, heard: (pid: Int, ended: Boolean) -> Unit) {
    val count = memScoped {
      val timeout = millis?.let {
        alloc<timespec>().also { time ->
          time.tv_sec = (it / MILLIS_PER_SECOND).convert()
          time.tv_nsec = (it % MILLIS_PER_SECOND * NANOS_PER_MILLI).convert()
        }
      }
      kevent(queue, null, 0, events, BATCH, timeout?.ptr)
    }
    for (i in 0 until count) {
      val event = events[i]
      if (event.filter.toInt() != EVFILT_PROC || event.flags.toInt() and EV_ERROR != 0) continue
      heard(event.ident.toInt(), event.fflags and NOTE_EXIT != 0u)
    }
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
