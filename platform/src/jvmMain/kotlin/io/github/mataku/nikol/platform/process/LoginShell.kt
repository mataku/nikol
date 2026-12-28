package io.github.mataku.nikol.platform.process

import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS

// Not $SHELL: an app started from a terminal inherits the shell of whatever started it, which can differ from the account's shell.
fun loginShell(): String {
  val uid = Libc.getuid.invoke() as Int
  val entry = Libc.getpwuid.invoke(uid) as MemorySegment
  val platform = ProcessPlatform.current
  if (entry == MemorySegment.NULL) return platform.fallbackShell
  val shell = entry.reinterpret(platform.passwdSize).get(ADDRESS, platform.passwdShellOffset)
  if (shell == MemorySegment.NULL) return platform.fallbackShell
  return shell.reinterpret(Long.MAX_VALUE).getString(0).ifEmpty { platform.fallbackShell }
}
