@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.terminal.server

import io.github.mataku.nikol.terminal.server.system.nikol_exit_code
import io.github.mataku.nikol.terminal.server.system.nikol_openpty
import io.github.mataku.nikol.terminal.server.system.nikol_set_window_size
import io.github.mataku.nikol.terminal.server.system.nikol_socketpair
import io.github.mataku.nikol.terminal.server.system.nikol_spawn
import io.github.mataku.nikol.terminal.protocol.asksForeground
import io.github.mataku.nikol.terminal.protocol.EventLogCodec
import io.github.mataku.nikol.terminal.protocol.STATUS_STATE_CLEAR
import io.github.mataku.nikol.terminal.protocol.TerminalColors
import io.github.mataku.nikol.terminal.protocol.WindowSize
import io.github.mataku.nikol.terminal.protocol.takesStatus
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
internal const val SPAWN_FAILED = 127
private const val TTY_NAME_BUFFER = 128
private const val WRITER_WAIT_MICROS = 1_000_000u
private const val WRITER_POLL_MICROS = 10_000u

// Far more than any program asks at once, and small enough that a flood of queries in a file being printed never fills the memory.
private const val MAX_PENDING_REPLY_BYTES = 1L shl 20

interface TerminalEvents {
  fun exited(code: Int)
}

// The app's end of a terminal: one socket, used by the output thread to write and by an input thread of its own to read.
private class AppLink(val socket: Int, val connection: Int) {
  var users = 2
}

// Input to the program has a thread of its own: a program that does not read fills the PTY, and the output thread must never block on that.
class PtyTerminal(private val helper: String, private val events: TerminalEvents, private val mayChangeForeground: (PtyTerminal) -> Unit = {}) {
  private val monitor = Monitor()
  private val queue = WriteQueue(MAX_PENDING_REPLY_BYTES)
  private var master = -1
  private var pid = -1
  private var slave = -1
  private var engine: VtEngine? = null
  private var closing = false
  private var closedWhileStarting = false

  // The server's copy of the end last handed to an app, kept until the app has it; guarded by monitor rather than output, so that an app's Received never waits behind output the app is slow to read.
  private var sent = -1
  private var sentOn = 0
  private var writerEnded = false

  // Held while a chunk of output is parsed and passed on, and while an app attaches: a snapshot then sits exactly between two chunks.
  private val output = Monitor()
  private var link: AppLink? = null
  private var finished = false
  private val recorder = EventRecorder()

  val processId: Int get() = monitor.locked { pid }

  /**
   * Starts the program; [exited] comes whether it starts or not.
   * [announce] gets the app's socket and the pid, and the app is attached before any output is read, so that it misses none.
   */
  fun start(
    argv: List<String>,
    environment: List<String>,
    directory: String?,
    fallbackDirectory: String?,
    size: WindowSize,
    colors: TerminalColors,
    connection: Int,
    announce: (appSocket: Int, pid: Int) -> Unit,
  ) {
    // Any failure ends as an exit: a terminal left without a program would never end, and the server would wait for it for ever.
    val started = try {
      engine = VtEngine(size, colors, queue::reply, ::recordStatus, recorder::prompt)
      val tty = openPty(size)
      // Not spawned on the caller, the thread that reads the app's messages: a chdir into a folder on a mount that stopped answering would hold every other terminal's resize, close and open until the mount times out.
      tty != null && startThread { spawnAndRun(argv, environment, tty, directory, fallbackDirectory, connection, announce) }
    } catch (e: Throwable) {
      ServerLog.write("cannot start a terminal: $e")
      false
    }
    if (!started) {
      monitor.locked {
        if (slave >= 0) close(slave)
        if (master >= 0) close(master)
        slave = -1
        master = -1
      }
      engine?.close()
      events.exited(SPAWN_FAILED)
    }
  }

  private fun spawnAndRun(
    argv: List<String>,
    environment: List<String>,
    tty: String,
    directory: String?,
    fallbackDirectory: String?,
    connection: Int,
    announce: (appSocket: Int, pid: Int) -> Unit,
  ) {
    // The directory was not checked by the app, and a failed chdir fails the whole spawn.
    var started = spawn(argv, environment, tty, directory)
    if (started == null && fallbackDirectory != null && directory != fallbackDirectory) started = spawn(argv, environment, tty, fallbackDirectory)
    // Held open until the program has the terminal: once the last slave descriptor closes, macOS resets its window size.
    close(slave)
    if (started == null) {
      monitor.locked {
        close(master)
        master = -1
      }
      engine?.close()
      events.exited(SPAWN_FAILED)
      return
    }
    try {
      val attached = attach(connection, withSnapshot = false) { socket, _, _ -> announce(socket, started) }
      // Not when a later app has the terminal already: the program is that app's now.
      if (!attached && output.locked { link == null }) monitor.locked { signal(SIGKILL) }
      // Without a writer the program would never get its input, so it is ended rather than left waiting.
      if (!startThread { writeLoop() }) {
        monitor.locked {
          writerEnded = true
          signal(SIGKILL)
        }
      }
      // A close that came while the program was starting found no program to end.
      if (monitor.locked { closedWhileStarting }) endProgram()
      // On this thread rather than one of its own, which could fail to start and leave the program never reaped.
      outputLoop()
    } catch (e: Throwable) {
      // Ended rather than left running: with nothing reading its output it would stop at its next write, and finish would wait on it for good.
      ServerLog.write("a terminal failed: $e")
      monitor.locked { signal(SIGKILL) }
    }
    finish()
  }

  /**
   * Connects the app on [connection], a number higher than that of every app before it: [announce] gets the app's socket and the snapshot's size, and must hand both to the app before it returns,
   * since the snapshot is written to the socket after it and output follows the snapshot.
   * Returns false when the terminal has ended, a later app has it, or a socket cannot be made.
   */
  fun attach(connection: Int, withSnapshot: Boolean, announce: (appSocket: Int, snapshotBytes: Int, eventBytes: Int) -> Unit): Boolean = output.locked {
    if (finished || (link?.connection ?: connection) > connection) return@locked false
    dropLink()
    val snapshot = if (withSnapshot) engine?.snapshot() ?: return@locked false else ByteArray(0)
    val events = if (withSnapshot) EventLogCodec.encode(recorder.log()) else ByteArray(0)
    val pair = IntArray(2)
    if (pair.usePinned { nikol_socketpair(it.addressOf(0)) } != 0) return@locked false
    // Kept until the app says it received it: closed at once, the end's only reference is the message in flight, and macOS's collector of descriptors in flight can then discard it while other sockets close, which ends the terminal's output before the app reads any.
    monitor.locked {
      closeSent()
      sent = pair[0]
      sentOn = connection
    }
    announce(pair[0], snapshot.size, events.size)
    val attached = AppLink(pair[1], connection)
    if (!writeAll(attached.socket, snapshot, snapshot.size) || !writeAll(attached.socket, events, events.size)) {
      close(attached.socket)
      monitor.locked { closeSent() }
      return@locked false
    }
    // Started before the link is set: the link has two users, and whichever releases it last closes it, so the input thread may end first.
    val reading = startThread {
      inputLoop(attached.socket)
      release(attached)
    }
    if (!reading) {
      close(attached.socket)
      monitor.locked { closeSent() }
      return@locked false
    }
    link = attached
    true
  }

  /** Lets go of the app on [connection] or an earlier one. */
  // Not of whichever app has the terminal: the next one is taken before the last one's terminals are let go, and may have this one by now.
  fun detach(connection: Int) = output.locked { if ((link?.connection ?: return@locked) <= connection) dropLink() }

  /** The app on [connection] holds the socket it was handed, or is gone, so the server's copy goes; until then the app's own close would not end the link. */
  fun received(connection: Int) = monitor.locked { if (sentOn <= connection) closeSent() }

  // Call with monitor held.
  private fun closeSent() {
    if (sent < 0) return
    close(sent)
    sent = -1
  }

  /** Records the program in the foreground when it changed, and returns it. Call from one thread at a time. */
  fun watchForeground(): Pair<Int, Boolean>? {
    val current = foreground() ?: return null
    val name = processName(current.first) ?: return current
    recorder.foreground(name, current.second)
    return current
  }

  // The program in front is recorded first when the last look still saw the shell, so that the report counts as the agent's.
  private fun recordStatus(status: RecordedStatus) {
    val clears = status.state == STATUS_STATE_CLEAR
    val front = if (clears) null else foreground() ?: return
    if (!takesStatus(clears, shellInFront = front?.second == true)) return
    if (front != null && recorder.foregroundIsShell) processName(front.first)?.let { recorder.foreground(it, false) }
    recorder.status(status)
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
    val started = monitor.locked {
      if (closing) return
      closing = true
      pid >= 0
    }
    if (started) endProgram()
  }

  private fun endProgram() {
    monitor.locked { signal(SIGHUP) }
    val timed = startThread {
      // Not a poll: the program gets a fixed time to end on SIGHUP before SIGKILL.
      @Suppress("SleepCall") usleep(KILL_AFTER_MICROS)
      monitor.locked { signal(SIGKILL) }
    }
    // Without the timer, a program that ignores SIGHUP would keep the server running for ever.
    if (!timed) monitor.locked { signal(SIGKILL) }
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
    val error = openingTwice { nikol_openpty(masterOut.ptr, slaveOut.ptr, name, size.cols.convert(), size.rows.convert()) }
    if (error != 0) {
      ServerLog.write("cannot open a terminal: ${errorText(error)}")
      return null
    }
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
    if (result != 0) {
      ServerLog.write("cannot start ${argv.firstOrNull().orEmpty()}${directory?.let { " in $it" }.orEmpty()} through $helper: ${errorText(result)}")
      return null
    }
    monitor.locked {
      pid = pidOut.value
      closedWhileStarting = closing
    }
    pidOut.value
  }

  // Read on while no app is attached, so that the program never blocks on a full PTY and the server's copy stays current.
  private fun outputLoop() {
    val buffer = ByteArray(READ_BUFFER)
    val program = ProgramOutput(master, pid)
    try {
      while (true) {
        val count = program.read(buffer)
        if (count < 0 && errno == EINTR) continue
        if (count <= 0) break
        output.locked {
          val app = link
          if (app != null && !writeAll(app.socket, buffer, count.toInt())) dropLink()
          engine?.feed(buffer, count.toInt())
        }
      }
    } finally {
      program.close()
    }
  }

  // Call with output held. Shutting the socket down ends its input thread, which then lets it close.
  private fun dropLink() {
    val app = link ?: return
    link = null
    monitor.locked { closeSent() }
    recorder.detached()
    platform.posix.shutdown(app.socket, platform.posix.SHUT_RDWR)
    release(app)
  }

  private fun inputLoop(app: Int) {
    val buffer = ByteArray(READ_BUFFER)
    while (true) {
      val count = buffer.usePinned { read(app, it.addressOf(0), READ_BUFFER.convert()) }
      if (count < 0 && errno == EINTR) continue
      if (count <= 0) return
      queue.put(buffer.copyOf(count.toInt()))
      if (asksForeground(buffer, count.toInt())) mayChangeForeground(this)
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
      // Polled, for a second at most: the monitor has no wait with a deadline, and a writer stuck in a write never reports its end.
      @Suppress("SleepCall") usleep(WRITER_POLL_MICROS)
      waited += WRITER_POLL_MICROS
    }
    // Closing under a blocked writer would block too, and could hit a descriptor number that was already reused, so a stuck writer keeps it.
    // On Linux a program that leaves a child of its own session on a full terminal can bring that about; it lasts no longer than the server, which only tests run there.
    monitor.locked {
      if (writerEnded && master >= 0) close(master)
      master = -1
    }
    output.locked {
      finished = true
      dropLink()
    }
    events.exited(code)
  }

  // Closed by whichever of the two threads on the socket ends last: closed under the other, its number could go to the next terminal, whose bytes that thread would then read.
  private fun release(app: AppLink) {
    val last = monitor.locked { --app.users == 0 }
    if (last) close(app.socket)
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
