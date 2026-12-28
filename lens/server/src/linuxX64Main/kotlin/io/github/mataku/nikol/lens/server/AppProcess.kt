@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.lens.server

import io.github.mataku.nikol.lens.server.sandbox.nikol_await_end
import io.github.mataku.nikol.lens.server.sandbox.nikol_pidfd_open
import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.ESRCH
import platform.posix.errno
import platform.posix.exit
import platform.posix.getppid

/** The app that started the server, [parent]. Made before the server enters its sandbox, which refuses to open a process. */
class AppProcess(parent: Int) {
  private val pidfd = nikol_pidfd_open(parent)

  init {
    // A parent that ended before the watch began is no longer the parent, and its number may be another process's by now.
    if ((pidfd < 0 && errno == ESRCH) || getppid() != parent) exit(0)
  }

  /** Ends the server when the app ends. */
  fun awaitEnd() {
    if (pidfd >= 0 && nikol_await_end(pidfd) > 0) exit(0)
  }
}
