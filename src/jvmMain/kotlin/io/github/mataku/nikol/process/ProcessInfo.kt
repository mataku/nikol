package io.github.mataku.nikol.process

import io.github.mataku.nikol.persist.procArgsVariables
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG

private const val PROC_PIDTBSDINFO = 3
private const val PROC_BSDINFO_SIZE = 136
private const val START_SECONDS_OFFSET = 120L
private const val START_MICROS_OFFSET = 128L

private const val PROCARGS_LIMIT = 4L * 1024 * 1024

private const val PROC_PIDVNODEPATHINFO = 9
private const val VNODE_INFO_SIZE = 152L
private const val MAXPATHLEN = 1024
private const val VNODE_PATH_INFO_SIZE = 2 * (VNODE_INFO_SIZE.toInt() + MAXPATHLEN)

object ProcessInfo {
  fun directory(pid: Int): String? = Arena.ofConfined().use { arena ->
    val info = arena.allocate(VNODE_PATH_INFO_SIZE.toLong())
    val length = Libc.procPidInfo.invoke(pid, PROC_PIDVNODEPATHINFO, 0L, info, VNODE_PATH_INFO_SIZE) as Int
    if (length < VNODE_PATH_INFO_SIZE) return null
    info.getString(VNODE_INFO_SIZE).ifEmpty { null }
  }

  fun startMillis(pid: Int): Long? = Arena.ofConfined().use { arena ->
    val info = arena.allocate(PROC_BSDINFO_SIZE.toLong())
    val length = Libc.procPidInfo.invoke(pid, PROC_PIDTBSDINFO, 0L, info, PROC_BSDINFO_SIZE) as Int
    if (length < PROC_BSDINFO_SIZE) return null
    info.get(JAVA_LONG, START_SECONDS_OFFSET) * 1000 + info.get(JAVA_LONG, START_MICROS_OFFSET) / 1000
  }

  /** The [names] variables of a process of the same user, read from `KERN_PROCARGS2`; the rest of its environment is dropped. */
  fun environment(pid: Int, names: Set<String>): Map<String, String>? = Arena.ofConfined().use { arena ->
    val name = arena.allocate(JAVA_INT, 3)
    name.setAtIndex(JAVA_INT, 0, Libc.CTL_KERN)
    name.setAtIndex(JAVA_INT, 1, Libc.KERN_PROCARGS2)
    name.setAtIndex(JAVA_INT, 2, pid)
    val capacity = argMax(arena) ?: return null
    val size = arena.allocate(JAVA_LONG)
    size.set(JAVA_LONG, 0, capacity)
    val buffer = arena.allocate(capacity)
    if (Libc.sysctl.invoke(name, 3, buffer, size, MemorySegment.NULL, 0L) as Int != 0) return null
    procArgsVariables(buffer.asSlice(0, size.get(JAVA_LONG, 0).coerceIn(0, capacity)).toArray(JAVA_BYTE), names)
  }

  private fun argMax(arena: Arena): Long? {
    val name = arena.allocate(JAVA_INT, 2)
    name.setAtIndex(JAVA_INT, 0, Libc.CTL_KERN)
    name.setAtIndex(JAVA_INT, 1, Libc.KERN_ARGMAX)
    val value = arena.allocate(JAVA_INT)
    val size = arena.allocate(JAVA_LONG)
    size.set(JAVA_LONG, 0, JAVA_INT.byteSize())
    if (Libc.sysctl.invoke(name, 2, value, size, MemorySegment.NULL, 0L) as Int != 0) return null
    return value.get(JAVA_INT, 0).toLong().takeIf { it in 1..PROCARGS_LIMIT }
  }
}
