package io.github.mataku.nikol.platform.control

import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG

private const val TIMEVAL_SIZE = 16

// struct timeval: a 64-bit tv_sec, then a 32-bit tv_usec padded to 16 bytes, or a 64-bit one on Linux; either is left at zero.
internal fun setTimeout(arena: Arena, socket: Int, level: Int, option: Int, seconds: Int) {
  val timeout = arena.allocate(TIMEVAL_SIZE.toLong())
  timeout.set(JAVA_LONG, 0, seconds.toLong())
  SocketLibc.setsockopt.invoke(socket, level, option, timeout, TIMEVAL_SIZE) as Int
}

internal fun timeout(arena: Arena, socket: Int, level: Int, option: Int): Long? {
  val timeout = arena.allocate(TIMEVAL_SIZE.toLong())
  val length = arena.allocateFrom(JAVA_INT, TIMEVAL_SIZE)
  if (SocketLibc.getsockopt.invoke(socket, level, option, timeout, length) as Int != 0) return null
  return timeout.get(JAVA_LONG, 0)
}
