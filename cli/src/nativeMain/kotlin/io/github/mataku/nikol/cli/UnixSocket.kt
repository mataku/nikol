@file:OptIn(ExperimentalForeignApi::class, UnsafeNumber::class)

package io.github.mataku.nikol.cli

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.UnsafeNumber
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import platform.posix.AF_UNIX
import platform.posix.SOCK_STREAM
import platform.posix.close
import platform.posix.connect
import platform.posix.memset
import platform.posix.sockaddr

/**
 * A descriptor connected to the socket at [path], after [prepare] had it.
 * Kotlin/Native's platform libraries leave out sys/un.h, so the system's sockaddr_un is given by hand: its [size], and its first two bytes, [head], which the path follows.
 */
internal fun connectSocket(path: String, size: Int, head: List<UByte>, prepare: (Int) -> Unit): Int {
  val bytes = path.encodeToByteArray()
  if (bytes.size >= size - 2) throw TransportException("socket path is too long")
  val fd = platform.posix.socket(AF_UNIX, SOCK_STREAM, 0)
  if (fd < 0) throw TransportException(errnoMessage("socket"))
  prepare(fd)
  val connected = memScoped {
    val address = allocArray<UByteVar>(size)
    memset(address, 0, size.convert())
    head.forEachIndexed { i, byte -> address[i] = byte }
    bytes.forEachIndexed { i, byte -> address[2 + i] = byte.toUByte() }
    connect(fd, address.reinterpret<sockaddr>(), size.convert())
  }
  if (connected != 0) {
    val message = errnoMessage("connect")
    close(fd)
    throw TransportException(message)
  }
  return fd
}
