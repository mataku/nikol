package io.github.mataku.nikol.platform.process

import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG

// The same number on every processor. Called by it, since glibc has a function for it only from 2.36 on.
private const val SYS_PIDFD_OPEN = 434L

private val syscall = linker.defaultLookup().function("syscall", JAVA_LONG, JAVA_LONG, JAVA_INT, JAVA_INT, variadicFrom = 1)

/** A descriptor that can be read once the process [pid] ends, closed in the programs the app starts, or -1 when there is no such process. */
internal fun openPidfd(pid: Int): Int = (syscall.invoke(SYS_PIDFD_OPEN, pid, 0) as Long).toInt()
