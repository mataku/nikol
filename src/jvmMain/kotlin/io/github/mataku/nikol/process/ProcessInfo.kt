package io.github.mataku.nikol.process

import java.lang.foreign.Arena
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

  fun parent(pid: Int): Int? = Arena.ofConfined().use { arena ->
    val info = arena.allocate(PROC_BSDINFO_SIZE.toLong())
    val length = Libc.procPidInfo.invoke(pid, PROC_PIDTBSDINFO, 0L, info, PROC_BSDINFO_SIZE) as Int
    if (length < PROC_BSDINFO_SIZE) return null
    info.get(JAVA_INT, PARENT_OFFSET)
  }
}
