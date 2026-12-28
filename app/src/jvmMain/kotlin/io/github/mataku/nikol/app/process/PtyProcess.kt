package io.github.mataku.nikol.app.process

import io.github.mataku.nikol.platform.ffi.checkOk
import io.github.mataku.nikol.platform.ffi.errno
import io.github.mataku.nikol.platform.ffi.errnoState
import io.github.mataku.nikol.app.ffi.nativeFile
import io.github.mataku.nikol.platform.process.Libc
import io.github.mataku.nikol.platform.process.ProcessPlatform
import io.github.mataku.nikol.platform.process.openFailure
import io.github.mataku.nikol.platform.process.openingTwice
import io.github.mataku.nikol.app.terminal.Foreground
import io.github.mataku.nikol.app.terminal.GridSize
import io.github.mataku.nikol.app.terminal.TerminalProcess
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_SHORT
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

private const val READ_BUFFER = 65536
private const val KILL_AFTER_MILLIS = 2000L
private const val WRITER_JOIN_MILLIS = 1000L
private const val SPAWN_FAILED = 127
// As a program ended by SIGHUP, the code a terminal's program gets when its terminal goes.
private const val UNREAPED_EXIT = 129
private const val MAX_WAIT_TRIES = 100


// Far more than any program asks at once, and small enough that a flood of queries in a file being printed never fills the heap.
private const val MAX_PENDING_REPLY_BYTES = 1L shl 20

class PtyProcess(
  private val argv: List<String>,
  private val environment: Map<String, String>,
  private val directory: String? = null,
  private val fallbackDirectory: String? = null,
  private val killAfterMillis: Long = KILL_AFTER_MILLIS,
) : TerminalProcess {
  private val platform = ProcessPlatform.current
  private val lock = Any()
  private val pending = LinkedBlockingQueue<ByteArray>()
  private val stop = ByteArray(0)
  private val pendingBytes = AtomicLong()
  private var master = -1
  private var pid = -1
  private var closing = false

  /** The path of the terminal's tty, known once [start] returns, for a program that draws into it from outside. */
  @Volatile var ttyName: String? = null
    private set

  override fun start(size: GridSize, listener: TerminalProcess.Listener) {
    // The directory is not checked before, since a check could wait on a mount that stopped answering, and a failed chdir fails the whole spawn.
    val spawned = runCatching { spawn(size, directory) }
      .recoverCatching { if (fallbackDirectory != null && directory != fallbackDirectory) spawn(size, fallbackDirectory) else throw it }
    thread(name = "pty-read", isDaemon = true) {
      if (spawned.isFailure) {
        System.err.println("cannot start ${argv.first()}: ${spawned.exceptionOrNull()?.message}")
        listener.onExit(SPAWN_FAILED)
      } else {
        val writer = thread(name = "pty-write", isDaemon = true) { writeLoop() }
        readLoop(listener)
        val code = reap()
        pending.put(stop)
        writer.join(WRITER_JOIN_MILLIS)
        release(writerEnded = !writer.isAlive)
        listener.onExit(code)
      }
    }
  }

  override fun write(bytes: ByteArray) {
    if (bytes.isEmpty()) return
    pendingBytes.addAndGet(bytes.size.toLong())
    pending.put(bytes.copyOf())
  }

  override fun reply(bytes: ByteArray) {
    if (pendingBytes.get() + bytes.size > MAX_PENDING_REPLY_BYTES) return
    write(bytes)
  }

  override fun resize(size: GridSize): Unit = synchronized(lock) {
    if (master < 0) return
    Arena.ofConfined().use { arena -> Libc.ioctl.invoke(master, platform.setWindowSize, winsize(arena, size)) as Int }
  }

  // The master must stay open here: on macOS close() blocks while another thread is reading it.
  // Ending the program makes the read return, and the reader then closes it.
  override fun close() {
    synchronized(lock) {
      if (closing || pid < 0) return
      closing = true
      signal(Libc.SIGHUP)
    }
    thread(name = "pty-kill", isDaemon = true) {
      // Not a poll: the program gets a fixed time to end on SIGHUP before SIGKILL.
      @Suppress("SleepCall") Thread.sleep(killAfterMillis)
      synchronized(lock) { signal(Libc.SIGKILL) }
    }
  }

  override fun foreground(): Foreground? = synchronized(lock) {
    if (master < 0 || pid < 0) return null
    val group = Libc.tcgetpgrp.invoke(master) as Int
    if (group <= 0) return null
    platform.name(group)?.let { Foreground(group, it, isShell = group == pid) }
  }

  override fun directory(): String? = synchronized(lock) {
    if (pid < 0) null else platform.directory(pid)
  }

  override fun processId(): Int? = synchronized(lock) { pid.takeIf { it >= 0 } }

  private fun signal(number: Int) {
    if (pid < 0) return
    Libc.kill.invoke(-pid, number) as Int
  }

  private fun spawn(size: GridSize, directory: String?) = Arena.ofConfined().use { arena ->
    val helper = nativeFile("ctty").absolutePath
    val fds = arena.allocate(8, 4)
    val slaveName = arena.allocate(128)
    val state = arena.errnoState()
    val window = winsize(arena, size)
    val error = openingTwice { if (Libc.openpty.invoke(state, fds, fds.asSlice(4), slaveName, MemorySegment.NULL, window) as Int == 0) 0 else openFailure(state.errno()) }
    check(error == 0) { "openpty failed: error $error" }
    val masterFd = fds.get(JAVA_INT, 0)
    val slaveFd = fds.get(JAVA_INT, 4)
    val actions = arena.allocate(platform.spawnActionsSize, 8)
    val attributes = arena.allocate(platform.spawnAttributesSize, 8)
    var actionsReady = false
    var attributesReady = false
    try {
      ttyName = slaveName.getString(0)
      checkOk(Libc.actionsInit.invoke(actions) as Int, "file_actions_init")
      actionsReady = true
      checkOk(Libc.attrInit.invoke(attributes) as Int, "spawnattr_init")
      attributesReady = true
      checkOk(Libc.actionsAddOpen.invoke(actions, 0, slaveName, Libc.O_RDWR, 0.toShort()) as Int, "addopen")
      checkOk(Libc.actionsAddDup2.invoke(actions, 0, 1) as Int, "adddup2")
      checkOk(Libc.actionsAddDup2.invoke(actions, 0, 2) as Int, "adddup2")
      if (directory != null) checkOk(Libc.actionsAddChdir.invoke(actions, arena.allocateFrom(directory)) as Int, "addchdir")
      platform.closeOthers(actions, 0..2)
      checkOk(Libc.attrSetFlags.invoke(attributes, platform.spawnFlags.toShort()) as Int, "setflags")
      checkOk(Libc.attrSetSigdefault.invoke(attributes, arena.allocate(platform.signalSetSize, 8).fill(-1)) as Int, "setsigdefault")
      checkOk(Libc.attrSetSigmask.invoke(attributes, arena.allocate(platform.signalSetSize, 8)) as Int, "setsigmask")
      val pidOut = arena.allocate(JAVA_INT)
      // posix_spawn cannot make the slave the controlling terminal on macOS, so the ctty helper does it before exec.
      checkOk(
        Libc.spawn.invoke(
          pidOut,
          arena.allocateFrom(helper),
          actions,
          attributes,
          strings(arena, listOf(helper) + argv),
          strings(arena, environment.map { "${it.key}=${it.value}" }),
        ) as Int,
        "posix_spawn",
      )
      synchronized(lock) {
        master = masterFd
        pid = pidOut.get(JAVA_INT, 0)
      }
    } catch (e: Throwable) {
      Libc.close.invoke(masterFd) as Int
      throw e
    } finally {
      Libc.close.invoke(slaveFd) as Int
      if (actionsReady) Libc.actionsDestroy.invoke(actions) as Int
      if (attributesReady) Libc.attrDestroy.invoke(attributes) as Int
    }
  }

  private fun readLoop(listener: TerminalProcess.Listener) = Arena.ofConfined().use { arena ->
    val native = arena.allocate(READ_BUFFER.toLong())
    val buffer = ByteArray(READ_BUFFER)
    platform.outputWait(master, pid).use { wait ->
      while (wait == null || wait.await()) {
        val count = Libc.read.invoke(master, native, READ_BUFFER.toLong()) as Long
        if (count <= 0) break
        MemorySegment.copy(native, JAVA_BYTE, 0, buffer, 0, count.toInt())
        listener.onOutput(buffer, count.toInt())
      }
    }
  }

  private fun writeLoop() {
    while (true) {
      val bytes = pending.take()
      if (bytes === stop) return
      val written = Arena.ofConfined().use { arena -> writeFully(arena, bytes) }
      pendingBytes.addAndGet(-bytes.size.toLong())
      if (!written) return
    }
  }

  private fun writeFully(arena: Arena, bytes: ByteArray): Boolean {
    val segment = arena.allocate(bytes.size.toLong())
    MemorySegment.copy(bytes, 0, segment, JAVA_BYTE, 0, bytes.size)
    var offset = 0L
    while (offset < bytes.size) {
      val count = Libc.write.invoke(master, segment.asSlice(offset), bytes.size - offset) as Long
      if (count <= 0) return false
      offset += count
    }
    return true
  }

  private fun reap(): Int = Arena.ofConfined().use { arena ->
    val status = arena.allocate(JAVA_INT)
    // errno is not read here, so a failed wait is tried again while the program still exists, as one interrupted by a signal (EINTR) would be.
    // Bounded, for a child that exists but cannot be waited for (ECHILD).
    var tries = 0
    var reaped: Int
    do {
      reaped = Libc.waitpid.invoke(pid, status, 0) as Int
    } while (reaped < 0 && ++tries < MAX_WAIT_TRIES && Libc.kill.invoke(pid, 0) as Int == 0)
    synchronized(lock) { pid = -1 }
    // No status came, so the program's own code is not known; not 0, which would read as a success.
    if (reaped < 0) return@use UNREAPED_EXIT
    val value = status.get(JAVA_INT, 0)
    val signal = value and 0x7F
    if (signal == 0) (value shr 8) and 0xFF else 128 + signal
  }

  // Closing under a blocked writer would block too, and could hit a descriptor number that was already reused.
  // On Linux it can stay blocked, and the master open, until a program left behind lets go of the terminal; left so, as only tests run there.
  private fun release(writerEnded: Boolean) = synchronized(lock) {
    if (writerEnded) Libc.close.invoke(master) as Int
    master = -1
  }

  private fun winsize(arena: Arena, size: GridSize): MemorySegment {
    val segment = arena.allocate(8, 2)
    segment.setAtIndex(JAVA_SHORT, 0, size.rows.toShort())
    segment.setAtIndex(JAVA_SHORT, 1, size.cols.toShort())
    return segment
  }

  private fun strings(arena: Arena, values: List<String>): MemorySegment {
    val array = arena.allocate(ADDRESS, values.size + 1L)
    values.forEachIndexed { i, value -> array.setAtIndex(ADDRESS, i.toLong(), arena.allocateFrom(value)) }
    return array
  }
}
