@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.cli

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import platform.posix.AF_UNIX
import platform.posix.F_SETNOSIGPIPE
import platform.posix.SOCK_STREAM
import platform.posix.close
import platform.posix.connect
import platform.posix.fcntl
import platform.posix.memset
import platform.posix.sockaddr

// Kotlin/Native's platform libraries leave out sys/un.h, so macOS's sockaddr_un is laid out by hand: a length byte, a family byte, then a 104-byte path.
private const val SOCKADDR_UN_SIZE = 106

fun socketPath(home: String): String = "$home/Library/Application Support/nikol/nikol.sock"

internal actual fun connectToNikol(home: String): Int = connectSocket(socketPath(home))

/** A descriptor connected to the socket at [path], whose writes never raise SIGPIPE. */
internal fun connectSocket(path: String): Int {
  val bytes = path.encodeToByteArray()
  val size = SOCKADDR_UN_SIZE
  if (bytes.size >= size - 2) throw TransportException("socket path is too long")
  val fd = platform.posix.socket(AF_UNIX, SOCK_STREAM, 0)
  if (fd < 0) throw TransportException(errnoMessage("socket"))
  fcntl(fd, F_SETNOSIGPIPE, 1)
  val connected = memScoped {
    val address = allocArray<UByteVar>(size)
    memset(address, 0, size.convert())
    address[0] = size.toUByte()
    address[1] = AF_UNIX.toUByte()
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
