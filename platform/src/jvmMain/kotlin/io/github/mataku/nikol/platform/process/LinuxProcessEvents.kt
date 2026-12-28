package io.github.mataku.nikol.platform.process

import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG

// The same number on every processor. Called by it, since glibc has a function for it only from 2.36 on.
private const val SYS_PIDFD_OPEN = 434L

private const val EPOLL_CLOEXEC = 0x80000
private const val EPOLL_CTL_ADD = 1
private const val EPOLL_CTL_DEL = 2
private const val EPOLLIN = 1

// struct epoll_event on x86-64, where it is packed: events (4), then the caller's own 8 bytes, here the process id and the number of the watch.
private const val EVENT_SIZE = 12L
private const val PID_OFFSET = 4L
private const val WATCH_OFFSET = 8L

private const val BATCH = 16

/**
 * The exits of processes, each through a pidfd that one epoll waits on, read by one thread.
 * [ProcessChange.EXEC] and [ProcessChange.SIGNAL] are never reported: Linux tells neither of another process to one without extra rights.
 */
internal class LinuxProcessEvents : ProcessEvents {
  private val libc = linker.defaultLookup()
  private val syscall = libc.function("syscall", JAVA_LONG, JAVA_LONG, JAVA_INT, JAVA_INT, variadicFrom = 1)
  private val epollCreate = libc.function("epoll_create1", JAVA_INT, JAVA_INT)
  private val epollControl = libc.function("epoll_ctl", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS)
  private val epollWait = libc.function("epoll_wait", JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT)
  private val queue = (epollCreate.invoke(EPOLL_CLOEXEC) as Int).also { check(it >= 0) { "epoll_create1 failed" } }
  private val events = Arena.ofAuto().allocate(EVENT_SIZE * BATCH, 8)

  /** [number] tells it from an earlier watch of the same process id, whose exit may still be on its way; the kernel gives descriptors out again at once. */
  private class Watch(val number: Int, val descriptor: Int)

  private val watches = HashMap<Int, Watch>()
  private var lastNumber = 0

  override fun watch(pid: Int, changes: Set<ProcessChange>): Boolean = synchronized(watches) {
    // Opened anew also for an id watched already, which may belong to another process by now.
    val descriptor = (syscall.invoke(SYS_PIDFD_OPEN, pid, 0) as Long).toInt()
    if (descriptor < 0) return false
    val number = ++lastNumber
    val added = Arena.ofConfined().use { arena ->
      val event = arena.allocate(EVENT_SIZE, 8)
      event.set(JAVA_INT, 0, EPOLLIN)
      event.set(JAVA_INT, PID_OFFSET, pid)
      event.set(JAVA_INT, WATCH_OFFSET, number)
      epollControl.invoke(queue, EPOLL_CTL_ADD, descriptor, event) as Int == 0
    }
    if (added) {
      forget(pid)
      watches[pid] = Watch(number, descriptor)
    } else {
      Libc.close.invoke(descriptor) as Int
    }
    added
  }

  override fun forget(pid: Int): Unit = synchronized(watches) {
    watches.remove(pid)?.let {
      // Closing alone leaves it in the queue while a child between fork and exec holds a copy.
      epollControl.invoke(queue, EPOLL_CTL_DEL, it.descriptor, MemorySegment.NULL) as Int
      Libc.close.invoke(it.descriptor) as Int
    }
  }

  override fun next(): List<ProcessEvent> {
    while (true) {
      val count = epollWait.invoke(queue, events, BATCH, -1) as Int
      if (count <= 0) continue
      val found = synchronized(watches) {
        (0 until count).mapNotNull { index ->
          val event = events.asSlice(index * EVENT_SIZE, EVENT_SIZE)
          val pid = event.get(JAVA_INT, PID_OFFSET)
          // Forgotten since the queue reported it, and perhaps watched again.
          if (watches[pid]?.number != event.get(JAVA_INT, WATCH_OFFSET)) return@mapNotNull null
          forget(pid)
          ProcessEvent(pid, setOf(ProcessChange.EXIT))
        }
      }
      if (found.isNotEmpty()) return found
    }
  }
}
