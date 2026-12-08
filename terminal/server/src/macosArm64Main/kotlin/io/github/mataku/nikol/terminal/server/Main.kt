@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.terminal.server

import io.github.mataku.nikol.terminal.server.system.nikol_ignore_sigpipe
import io.github.mataku.nikol.terminal.protocol.FOLDER_HELD_EXIT
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.addressOf
import platform.posix.EEXIST
import platform.posix.F_GETFD
import platform.posix.LOCK_EX
import platform.posix.LOCK_NB
import platform.posix.O_CLOEXEC
import platform.posix.flock
import platform.posix.O_CREAT
import platform.posix.O_NOFOLLOW
import platform.posix.O_NONBLOCK
import platform.posix.O_RDWR
import platform.posix.O_TRUNC
import platform.posix.O_WRONLY
import platform.posix.S_IFDIR
import platform.posix.S_IFMT
import platform.posix.close
import platform.posix.errno
import platform.posix.exit
import platform.posix.fcntl
import platform.posix.getuid
import platform.posix.lstat
import platform.posix.mkdir
import platform.posix.open
import platform.posix.stat
import platform.posix.write

const val CONTROL_FD = 3

fun main(args: Array<String>) {
  // Started with descriptor 3 alone, the first PTY and sockets would take 0 to 2, and anything printed would go into a tab.
  for (fd in 0..2) if (fcntl(fd, F_GETFD) < 0) open("/dev/null", O_RDWR)
  if (args.size != 2) {
    println("usage: nikol-terminal-server <ctty helper> <folder>")
    exit(2)
  }
  if (!privateFolder(args[1])) {
    println("nikol-terminal-server: ${args[1]} is not a folder only this user can reach")
    exit(2)
  }
  // A second server in the folder would take the socket's name, and the first, with its programs, could never be reached again.
  val lock = open("${args[1]}/lock", O_RDWR or O_CREAT or O_NOFOLLOW or O_CLOEXEC, "600".toUShort(8))
  if (lock < 0) {
    println("nikol-terminal-server: cannot open ${args[1]}/lock")
    exit(2)
  }
  // Told apart from a lock file that cannot be opened: the app waits for a held folder to be given up, which an unopenable file never is.
  if (flock(lock, LOCK_EX or LOCK_NB) != 0) exit(FOLDER_HELD_EXIT)
  ServerLog.open(args[1])
  // Programs get every signal back at its default when they start, so ignoring SIGPIPE here does not reach them.
  nikol_ignore_sigpipe()
  TerminalServer(args[0], args[1], lock).run(CONTROL_FD)
  exit(0)
}

// Another user's folder, or one others can enter, would let them reach the socket or plant the ended file.
private fun privateFolder(path: String): Boolean = memScoped {
  if (mkdir(path, "700".toUShort(8)) != 0 && errno != EEXIST) return false
  val info = alloc<stat>()
  if (lstat(path, info.ptr) != 0) return false
  info.st_mode.toInt() and S_IFMT == S_IFDIR && info.st_uid == getuid() && info.st_mode.toInt() and "077".toInt(8) == 0
}

internal fun writePrivateFile(path: String, text: String) {
  // Without a reader, a FIFO put in its place makes the open fail rather than wait, which would keep the folder locked.
  val fd = open(path, O_WRONLY or O_CREAT or O_TRUNC or O_NOFOLLOW or O_NONBLOCK, "600".toUShort(8))
  if (fd < 0) return
  val bytes = text.encodeToByteArray()
  bytes.usePinned { write(fd, it.addressOf(0), bytes.size.convert()) }
  close(fd)
}
