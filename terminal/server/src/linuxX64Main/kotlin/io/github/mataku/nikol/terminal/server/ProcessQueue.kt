@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.terminal.server

import io.github.mataku.nikol.terminal.server.system.nikol_ended
import io.github.mataku.nikol.terminal.server.system.nikol_epoll_add
import io.github.mataku.nikol.terminal.server.system.nikol_epoll_next
import io.github.mataku.nikol.terminal.server.system.nikol_epoll_remove
import io.github.mataku.nikol.terminal.server.system.nikol_pidfd_open
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.linux.EFD_CLOEXEC
import platform.linux.EFD_NONBLOCK
import platform.linux.EPOLL_CLOEXEC
import platform.linux.epoll_create1
import platform.linux.eventfd
import platform.linux.eventfd_read
import platform.linux.eventfd_write
import platform.posix.close

// The data of the event that wakes the wait; those of processes are numbered from 1.
private const val WAKE = 0L

/**
 * The ends of the shells and programs of the terminals, each through a pidfd that one epoll waits on. [await] is for one thread; the rest may be called from any.
 * Linux tells of neither a process's signals nor its exec, so a program that replaces itself keeps its old name until the next look.
 */
internal class ProcessQueue {
  private class Watch(val number: Long, val descriptor: Int)

  private val queue = epoll_create1(EPOLL_CLOEXEC.convert())
  private val waker = eventfd(0, EFD_CLOEXEC or EFD_NONBLOCK)
  private val monitor = Monitor()
  private val watches = HashMap<Int, Watch>()

  // Numbered rather than known by the descriptor, which the kernel gives out again at once: an event still on its way could otherwise be taken for a later process's.
  private var lastNumber = WAKE

  /** False when there is no queue to be had. */
  fun open(): Boolean = queue >= 0 && waker >= 0 && nikol_epoll_add(queue, waker, WAKE.convert()) == 0

  /** Reports the end of the shell [pid]; false when it is gone. */
  fun watchShell(pid: Int): Boolean = watch(pid)

  /** Reports the end of the program [pid]; false when it is gone. */
  fun watchProgram(pid: Int): Boolean = watch(pid)

  private fun watch(pid: Int): Boolean = monitor.locked {
    val descriptor = nikol_pidfd_open(pid)
    if (descriptor < 0) return@locked false
    // One that ended but was not waited for yet still opens.
    if (nikol_ended(descriptor) != 0) {
      close(descriptor)
      return@locked false
    }
    val number = ++lastNumber
    if (nikol_epoll_add(queue, descriptor, number.convert()) != 0) {
      close(descriptor)
      return@locked false
    }
    drop(pid)
    watches[pid] = Watch(number, descriptor)
    true
  }

  fun forget(pid: Int) = monitor.locked { drop(pid) }

  // Call with monitor held. Taken out of the queue by name: closing alone leaves it there while a child between fork and exec holds a copy.
  private fun drop(pid: Int) {
    val watch = watches.remove(pid) ?: return
    nikol_epoll_remove(queue, watch.descriptor)
    close(watch.descriptor)
  }

  /** Makes [await] return. */
  fun wake() {
    eventfd_write(waker, 1u)
  }

  /** Waits until a watched process ends, [wake] is called or [millis] pass, for ever when null, and gives what happened to [heard]. */
  fun await(millis: Long?, heard: (pid: Int, ended: Boolean) -> Unit) {
    val number = memScoped {
      val data = alloc<ULongVar>()
      if (nikol_epoll_next(queue, millis?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt() ?: -1, data.ptr) <= 0) return
      if (data.value.toLong() == WAKE) {
        val count = alloc<ULongVar>()
        eventfd_read(waker, count.ptr)
        return
      }
      data.value.toLong()
    }
    val pid = monitor.locked { watches.entries.firstOrNull { it.value.number == number }?.key?.also(::drop) } ?: return
    heard(pid, true)
  }
}
