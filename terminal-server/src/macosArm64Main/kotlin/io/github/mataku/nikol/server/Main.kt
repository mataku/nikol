@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.server

import io.github.mataku.nikol.server.system.nikol_ignore_sigpipe
import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.F_GETFD
import platform.posix.O_RDWR
import platform.posix.exit
import platform.posix.fcntl
import platform.posix.open

const val CONTROL_FD = 3

fun main(args: Array<String>) {
  // Started with descriptor 3 alone, the first PTY and sockets would take 0 to 2, and anything printed would go into a tab.
  for (fd in 0..2) if (fcntl(fd, F_GETFD) < 0) open("/dev/null", O_RDWR)
  if (args.size != 1) {
    println("usage: nikol-terminal-server <ctty helper>")
    exit(2)
  }
  // Programs get every signal back at its default when they start, so ignoring SIGPIPE here does not reach them.
  nikol_ignore_sigpipe()
  TerminalServer(CONTROL_FD, args[0]).run()
  exit(0)
}
