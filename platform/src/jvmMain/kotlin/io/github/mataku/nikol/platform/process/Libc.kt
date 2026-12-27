package io.github.mataku.nikol.platform.process

import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.foreign.ValueLayout.JAVA_SHORT

/** The calls and values that are the same on every POSIX system; the rest is [ProcessPlatform]'s. */
object Libc {
  private val libc = linker.defaultLookup()

  @JvmField val openpty = libc.function("openpty", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, capturesErrno = true)
  @JvmField val ioctl = libc.function("ioctl", JAVA_INT, JAVA_INT, JAVA_LONG, ADDRESS, variadicFrom = 2)
  @JvmField val read = libc.function("read", JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG)

  // Declared without the variadic mode, which open reads only when it creates the file.
  @JvmField val open = libc.function("open", JAVA_INT, ADDRESS, JAVA_INT)
  @JvmField val write = libc.function("write", JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG)
  @JvmField val close = libc.function("close", JAVA_INT, JAVA_INT)
  @JvmField val kill = libc.function("kill", JAVA_INT, JAVA_INT, JAVA_INT)
  @JvmField val waitpid = libc.function("waitpid", JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT)
  @JvmField val spawn = libc.function("posix_spawn", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS)
  @JvmField val attrInit = libc.function("posix_spawnattr_init", JAVA_INT, ADDRESS)
  @JvmField val attrDestroy = libc.function("posix_spawnattr_destroy", JAVA_INT, ADDRESS)
  @JvmField val attrSetFlags = libc.function("posix_spawnattr_setflags", JAVA_INT, ADDRESS, JAVA_SHORT)
  @JvmField val attrSetSigdefault = libc.function("posix_spawnattr_setsigdefault", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val attrSetSigmask = libc.function("posix_spawnattr_setsigmask", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val actionsInit = libc.function("posix_spawn_file_actions_init", JAVA_INT, ADDRESS)
  @JvmField val actionsDestroy = libc.function("posix_spawn_file_actions_destroy", JAVA_INT, ADDRESS)
  @JvmField val actionsAddOpen = libc.function("posix_spawn_file_actions_addopen", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, JAVA_SHORT)
  @JvmField val actionsAddDup2 = libc.function("posix_spawn_file_actions_adddup2", JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT)
  @JvmField val actionsAddChdir = libc.function("posix_spawn_file_actions_addchdir_np", JAVA_INT, ADDRESS, ADDRESS)

  @JvmField val tcgetpgrp = libc.function("tcgetpgrp", JAVA_INT, JAVA_INT)

  @JvmField val gethostname = libc.function("gethostname", JAVA_INT, ADDRESS, JAVA_LONG)

  @JvmField val getuid = libc.function("getuid", JAVA_INT)
  @JvmField val getpwuid = libc.function("getpwuid", ADDRESS, JAVA_INT)

  const val O_RDWR = 2
  const val SIGHUP = 1
  const val SIGKILL = 9
  const val SIGTERM = 15
}
