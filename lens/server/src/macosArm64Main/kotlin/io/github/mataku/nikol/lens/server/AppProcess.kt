@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.lens.server

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.darwin.EVFILT_PROC
import platform.darwin.EV_ADD
import platform.darwin.NOTE_EXIT
import platform.darwin.kevent
import platform.darwin.kqueue
import platform.posix.EINTR
import platform.posix.errno
import platform.posix.exit
import platform.posix.getppid

/** The app that started the server, [parent]. Made before the server enters its sandbox. */
class AppProcess(private val parent: Int) {
  /**
   * Ends the server when the app ends.
   * Told by kqueue the moment it does, rather than asking for the parent on a timer, which would wake for nothing and notice late.
   */
  fun awaitEnd() {
    val queue = kqueue()
    if (queue < 0) return
    memScoped {
      val change = alloc<kevent>()
      change.ident = parent.convert()
      change.filter = EVFILT_PROC.convert()
      change.flags = EV_ADD.convert()
      change.fflags = NOTE_EXIT.convert()
      // Fails when the parent is already gone, and a parent that ended before the watch began is no longer the parent.
      if (kevent(queue, change.ptr, 1, null, 0, null) < 0 || getppid() != parent) exit(0)
      val happened = alloc<kevent>()
      while (true) {
        val count = kevent(queue, null, 0, happened.ptr, 1, null)
        if (count > 0 || (count < 0 && errno != EINTR)) exit(0)
      }
    }
  }
}
