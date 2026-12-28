package io.github.mataku.nikol.platform.process

import io.github.mataku.nikol.platform.ffi.checkOk
import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import java.io.IOException
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.nio.file.Files
import java.nio.file.Path

private const val CLOCK_REALTIME = 0
private const val CLOCK_BOOTTIME = 7
private const val TIMESPEC_SIZE = 16L

// USER_HZ, which the kernel gives /proc's times in whatever its own tick is: 100 a second on every processor Nikol knows.
private const val MILLIS_PER_TICK = 10

// Counted in /proc/<pid>/stat from the field after the name, which is the state, the third of proc(5).
private const val PARENT_FIELD = 1
private const val START_FIELD = 19

private const val DELETED = " (deleted)"

/** Linux with glibc, through `/proc`. */
internal object LinuxProcessPlatform : ProcessPlatform {
  private val libc = linker.defaultLookup()
  private val clockGettime = libc.function("clock_gettime", JAVA_INT, JAVA_INT, ADDRESS)
  private val actionsAddClose = libc.function("posix_spawn_file_actions_addclose", JAVA_INT, ADDRESS, JAVA_INT)
  private val actionsAddClosefrom = libc.function("posix_spawn_file_actions_addclosefrom_np", JAVA_INT, ADDRESS, JAVA_INT)

  // Taken once: a process is known by its id and its start time, so the time must read the same on each call, which it would not with the clocks read again.
  private val bootMillis = clockMillis(CLOCK_REALTIME) - clockMillis(CLOCK_BOOTTIME)

  override val setWindowSize = 0x5414L

  // POSIX_SPAWN_SETSID, POSIX_SPAWN_SETSIGDEF and POSIX_SPAWN_SETSIGMASK.
  override val spawnFlags = 0x80 or 0x04 or 0x08

  // The structs themselves, unlike macOS's pointers.
  override val spawnAttributesSize = 336L
  override val spawnActionsSize = 80L
  override val signalSetSize = 128L

  override fun closeOthers(actions: MemorySegment, made: IntRange) {
    // One that is closed already is no error to the spawn.
    for (descriptor in 0 until made.first) checkOk(actionsAddClose.invoke(actions, descriptor) as Int, "addclose")
    checkOk(actionsAddClosefrom.invoke(actions, made.last + 1) as Int, "addclosefrom")
  }

  override val passwdShellOffset = 40L
  override val passwdSize = 48L

  override val fallbackShell = "/bin/sh"

  override fun outputWait(terminal: Int, pid: Int): OutputWait? = openPidfd(pid).takeIf { it >= 0 }?.let { LinuxOutputWait(terminal, it) }

  // Without -i, sh reads no startup file.
  override fun commandLine(command: String) = listOf("/bin/sh", "-c", command)

  override val idleCommandLine = listOf("/bin/sleep", "2147483647")

  /** At most 15 bytes, where the kernel cuts it. */
  override fun name(pid: Int): String? = read(pid, "comm")?.removeSuffix("\n")?.ifEmpty { null }

  override fun directory(pid: Int): String? = try {
    // A folder that was deleted, or that lies outside the root this process sees, is given under a name that opens nothing.
    Files.readSymbolicLink(Path.of("/proc/$pid/cwd")).toString().takeIf { it.startsWith("/") && !it.endsWith(DELETED) }
  } catch (_: IOException) {
    null
  }

  override fun startMillis(pid: Int): Long? = stat(pid)?.getOrNull(START_FIELD)?.toLongOrNull()?.let { bootMillis + it * MILLIS_PER_TICK }

  override fun parent(pid: Int): Int? = stat(pid)?.getOrNull(PARENT_FIELD)?.toIntOrNull()

  // Exits alone: what needs EXEC or SIGNAL, as the foreground watch does, hears nothing of them here.
  override fun processEvents(): ProcessEvents = LinuxProcessEvents()

  // From the last parenthesis on: the name before it is the program's to choose, spaces and parentheses included.
  private fun stat(pid: Int): List<String>? = read(pid, "stat")?.substringAfterLast(") ", "")?.trim()?.split(' ')

  private fun read(pid: Int, file: String): String? = try {
    Files.readAllBytes(Path.of("/proc/$pid/$file")).decodeToString()
  } catch (_: IOException) {
    null
  }

  private fun clockMillis(clock: Int): Long = Arena.ofConfined().use { arena ->
    val time = arena.allocate(TIMESPEC_SIZE, 8)
    checkOk(clockGettime.invoke(clock, time) as Int, "clock_gettime")
    time.get(JAVA_LONG, 0) * 1000 + time.get(JAVA_LONG, 8) / 1_000_000
  }
}
