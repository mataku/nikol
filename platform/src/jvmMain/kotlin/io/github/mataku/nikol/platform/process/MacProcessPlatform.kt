package io.github.mataku.nikol.platform.process

import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG

private const val PROC_PIDTBSDINFO = 3
private const val PROC_BSDINFO_SIZE = 136
private const val PARENT_OFFSET = 16L
private const val START_SECONDS_OFFSET = 120L
private const val START_MICROS_OFFSET = 128L

private const val PROC_PIDVNODEPATHINFO = 9
private const val VNODE_INFO_SIZE = 152L
private const val MAXPATHLEN = 1024
private const val VNODE_PATH_INFO_SIZE = 2 * (VNODE_INFO_SIZE.toInt() + MAXPATHLEN)

private const val PROC_NAME_BUFFER = 64

/** macOS, through libproc. */
internal object MacProcessPlatform : ProcessPlatform {
  private val libc = linker.defaultLookup()
  private val procName = libc.function("proc_name", JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT)
  private val procPidInfo = libc.function("proc_pidinfo", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_LONG, ADDRESS, JAVA_INT)

  override val setWindowSize = 0x80087467L

  // POSIX_SPAWN_SETSID, POSIX_SPAWN_CLOEXEC_DEFAULT (Apple's own), POSIX_SPAWN_SETSIGDEF and POSIX_SPAWN_SETSIGMASK.
  override val spawnFlags = 0x400 or 0x4000 or 0x04 or 0x08

  // posix_spawnattr_t and posix_spawn_file_actions_t are pointers the init calls fill, and sigset_t is a 32-bit word.
  override val spawnAttributesSize = 8L
  override val spawnActionsSize = 8L
  override val signalSetSize = 4L

  // POSIX_SPAWN_CLOEXEC_DEFAULT closes them.
  override fun closeOthers(actions: MemorySegment, made: IntRange) = Unit

  override val passwdShellOffset = 56L
  override val passwdSize = 72L

  override val fallbackShell = "/bin/zsh"

  // The terminal is taken from every process once the one that leads its session ends.
  override fun outputWait(terminal: Int, pid: Int): OutputWait? = null

  override fun commandLine(command: String) = listOf("/bin/zsh", "-f", "-c", command)

  override val idleCommandLine = listOf("/bin/sleep", "2147483647")

  override fun name(pid: Int): String? = Arena.ofConfined().use { arena ->
    val name = arena.allocate(PROC_NAME_BUFFER.toLong())
    val length = procName.invoke(pid, name, PROC_NAME_BUFFER) as Int
    if (length <= 0) null else name.getString(0)
  }

  override fun directory(pid: Int): String? = Arena.ofConfined().use { arena ->
    val info = arena.allocate(VNODE_PATH_INFO_SIZE.toLong())
    val length = procPidInfo.invoke(pid, PROC_PIDVNODEPATHINFO, 0L, info, VNODE_PATH_INFO_SIZE) as Int
    if (length < VNODE_PATH_INFO_SIZE) return null
    info.getString(VNODE_INFO_SIZE).ifEmpty { null }
  }

  override fun startMillis(pid: Int): Long? = Arena.ofConfined().use { arena ->
    val info = arena.allocate(PROC_BSDINFO_SIZE.toLong())
    val length = procPidInfo.invoke(pid, PROC_PIDTBSDINFO, 0L, info, PROC_BSDINFO_SIZE) as Int
    if (length < PROC_BSDINFO_SIZE) return null
    info.get(JAVA_LONG, START_SECONDS_OFFSET) * 1000 + info.get(JAVA_LONG, START_MICROS_OFFSET) / 1000
  }

  override fun processEvents(): ProcessEvents = MacProcessEvents()

  override fun parent(pid: Int): Int? = Arena.ofConfined().use { arena ->
    val info = arena.allocate(PROC_BSDINFO_SIZE.toLong())
    val length = procPidInfo.invoke(pid, PROC_PIDTBSDINFO, 0L, info, PROC_BSDINFO_SIZE) as Int
    if (length < PROC_BSDINFO_SIZE) return null
    info.get(JAVA_INT, PARENT_OFFSET)
  }
}
