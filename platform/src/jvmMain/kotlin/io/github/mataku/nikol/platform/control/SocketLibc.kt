package io.github.mataku.nikol.platform.control

import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG

/** The socket calls and values that are the same on every POSIX system; the rest is [SocketPlatform]'s. */
object SocketLibc {
  private val libc = linker.defaultLookup()

  @JvmField val socket = libc.function("socket", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT)
  @JvmField val bind = libc.function("bind", JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT)
  @JvmField val listen = libc.function("listen", JAVA_INT, JAVA_INT, JAVA_INT)
  @JvmField val accept = libc.function("accept", JAVA_INT, JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val poll = libc.function("poll", JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT)
  @JvmField val getsockopt = libc.function("getsockopt", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val setsockopt = libc.function("setsockopt", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT)
  @JvmField val read = libc.function("read", JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG)
  @JvmField val send = libc.function("send", JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG, JAVA_INT)
  @JvmField val close = libc.function("close", JAVA_INT, JAVA_INT)

  const val AF_UNIX = 1
  const val SOCK_STREAM = 1
  const val POLLIN: Short = 0x0001
  const val POLLFD_SIZE = 8
}
