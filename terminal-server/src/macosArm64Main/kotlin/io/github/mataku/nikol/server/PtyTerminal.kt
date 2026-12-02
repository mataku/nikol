@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.server

import io.github.mataku.nikol.server.system.nikol_exit_code
import io.github.mataku.nikol.server.system.nikol_openpty
import io.github.mataku.nikol.server.system.nikol_set_window_size
import io.github.mataku.nikol.server.system.nikol_socketpair
import io.github.mataku.nikol.server.system.nikol_spawn
import io.github.mataku.nikol.terminalserver.TerminalColors
import io.github.mataku.nikol.terminalserver.WindowSize
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.posix.EINTR
import platform.posix.SIGHUP
import platform.posix.SIGKILL
import platform.posix.close
import platform.posix.errno
import platform.posix.kill
import platform.posix.read
import platform.posix.tcgetpgrp
import platform.posix.usleep
import platform.posix.waitpid
import platform.posix.write

private const val READ_BUFFER = 65536
private const val KILL_AFTER_MICROS = 2_000_000u
private const val SPAWN_FAILED = 127
private const val TTY_NAME_BUFFER = 128
private const val WRITER_WAIT_MICROS = 1_000_000u
private const val WRITER_POLL_MICROS = 10_000u

// Far more than any program asks at once, and small enough that a flood of queries in a file being printed never fills the memory.
private const val MAX_PENDING_REPLY_BYTES = 1L shl 20

interface TerminalEvents {
  fun opened(appSocket: Int, pid: Int)

  fun exited(code: Int)
}

// Input to the program has a thread of its own: a program that does not read fills the PTY, and the output thread must never block on that.
class PtyTerminal(private val helper: String, private val events: TerminalEvents) {
  private val monitor = Monitor()
  private val queue = WriteQueue(MAX_PENDING_REPLY_BYTES)
  private var master = -1
  private var pid = -1
  private var appSide = -1
  private var slave = -1
  private var engine: VtEngine? = null
  private var closing = false
  private var writerEnded = false
  private var socketUsers = 2

  fun start(argv: List<String>, environment: List<String>, directory: String?, fallbackDirectory: String?, size: WindowSize, colors: TerminalColors) {
    engine = VtEngine(size, colors, queue::reply)
    val tty = openPty(size)
    if (tty == null) {
      engine?.close()
      events.exited(SPAWN_FAILED)
      return
    }
    // The directory was checked by the app, but it can be removed before the shell starts, and a failed chdir fails the whole spawn.
    var started = spawn(argv, environment, tty, directory)
    if (started == null && fallbackDirectory != null && directory != fallbackDirectory) started = spawn(argv, environment, tty, fallbackDirectory)
    // Held open until the program has the terminal: once the last slave descriptor closes, macOS resets its window size.
    close(slave)
    if (started == null) {
      close(master)
      master = -1
      engine?.close()
      events.exited(SPAWN_FAILED)
      return
    }
    val pair = IntArray(2)
    val paired = pair.usePinned { nikol_socketpair(it.addressOf(0)) }
    if (paired != 0) {
      monitor.locked {
        writerEnded = true
        signal(SIGKILL)
      }
      startThread { finish() }
      return
    }
    appSide = pair[0]
    val serverSide = pair[1]
    events.opened(appSide, started)
    close(appSide)
    startThread { writeLoop() }
    startThread {
      inputLoop(serverSide)
      release(serverSide)
    }
    startThread {
      outputLoop(serverSide)
      finish()
      platform.posix.shutdown(serverSide, platform.posix.SHUT_RDWR)
      release(serverSide)
    }
  }

  fun resize(size: WindowSize) {
    engine?.resize(size)
    monitor.locked { if (master >= 0) nikol_set_window_size(master, size.cols.convert(), size.rows.convert()) }
  }

  fun setColors(colors: TerminalColors) {
    engine?.setColors(colors)
  }

  // The master must stay open here: on macOS close() blocks while another thread is reading it.
  // Ending the program makes the read return, and the reader then closes it.
  fun close() {
    monitor.locked {
      if (closing || pid < 0) return
      closing = true
      signal(SIGHUP)
    }
    startThread {
      usleep(KILL_AFTER_MICROS)
      monitor.locked { signal(SIGKILL) }
    }
  }

  fun foreground(): Pair<Int, Boolean>? = monitor.locked {
    if (master < 0 || pid < 0) return@locked null
    val group = tcgetpgrp(master)
    if (group <= 0) null else group to (group == pid)
  }

  private fun openPty(size: WindowSize): String? = memScoped {
    val masterOut = alloc<IntVar>()
    val slaveOut = alloc<IntVar>()
    val name = allocArray<ByteVar>(TTY_NAME_BUFFER)
    if (nikol_openpty(masterOut.ptr, slaveOut.ptr, name, size.cols.convert(), size.rows.convert()) != 0) return null
    slave = slaveOut.value
    master = masterOut.value
    platform.posix.fcntl(master, platform.posix.F_SETFD, platform.posix.FD_CLOEXEC)
    name.toKString()
  }

  private fun spawn(argv: List<String>, environment: List<String>, tty: String, directory: String?): Int? = memScoped {
    val arguments = allocArrayOf(*(listOf(helper) + argv).map { it.cstr.ptr }.toTypedArray(), null)
    val variables = allocArrayOf(*environment.map { it.cstr.ptr }.toTypedArray(), null)
    val pidOut = alloc<IntVar>()
    val result = nikol_spawn(helper, arguments, variables, tty, directory, pidOut.ptr)
    if (result != 0) return null
    monitor.locked { pid = pidOut.value }
    pidOut.value
  }

  private fun outputLoop(app: Int) {
    val buffer = ByteArray(READ_BUFFER)
    var appGone = false
    while (true) {
      val count = buffer.usePinned { read(master, it.addressOf(0), READ_BUFFER.convert()) }
      if (count < 0 && errno == EINTR) continue
      if (count <= 0) break
      // Once the app is gone the output is still read, so that the program does not block on a full PTY before its SIGHUP arrives.
      if (!appGone) appGone = !writeAll(app, buffer, count.toInt())
      engine?.feed(buffer, count.toInt())
    }
  }

  private fun inputLoop(app: Int) {
    val buffer = ByteArray(READ_BUFFER)
    while (true) {
      val count = buffer.usePinned { read(app, it.addressOf(0), READ_BUFFER.convert()) }
      if (count < 0 && errno == EINTR) continue
      if (count <= 0) return
      queue.put(buffer.copyOf(count.toInt()))
    }
  }

  private fun writeLoop() {
    while (true) {
      val bytes = queue.take() ?: break
      val written = writeAll(master, bytes, bytes.size)
      queue.written(bytes.size)
      if (!written) break
    }
    monitor.locked { writerEnded = true }
  }

  private fun finish() {
    val code = memScoped {
      val status = alloc<IntVar>()
      var reaped: Int
      do {
        reaped = waitpid(pid, status.ptr, 0)
      } while (reaped < 0 && errno == EINTR)
      nikol_exit_code(status.value)
    }
    monitor.locked { pid = -1 }
    queue.stop()
    engine?.close()
    var waited = 0u
    while (!monitor.locked { writerEnded } && waited < WRITER_WAIT_MICROS) {
      usleep(WRITER_POLL_MICROS)
      waited += WRITER_POLL_MICROS
    }
    // Closing under a blocked writer would block too, and could hit a descriptor number that was already reused, so a stuck writer keeps it.
    monitor.locked {
      if (writerEnded && master >= 0) close(master)
      master = -1
    }
    events.exited(code)
  }

  // Closed by whichever of the two threads on the socket ends last: closed under the other, its number could go to the next terminal, whose bytes that thread would then read.
  private fun release(socket: Int) {
    val last = monitor.locked { --socketUsers == 0 }
    if (last) close(socket)
  }

  private fun signal(number: Int) {
    if (pid > 0) kill(-pid, number)
  }
}

internal fun writeAll(fd: Int, bytes: ByteArray, length: Int): Boolean {
  var offset = 0
  while (offset < length) {
    val count = bytes.usePinned { write(fd, it.addressOf(offset), (length - offset).convert()) }
    if (count < 0 && errno == EINTR) continue
    if (count <= 0) return false
    offset += count.toInt()
  }
  return true
}
