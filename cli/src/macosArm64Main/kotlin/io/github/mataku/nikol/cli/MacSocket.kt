@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.cli

import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.AF_UNIX
import platform.posix.F_SETNOSIGPIPE
import platform.posix.fcntl

// macOS's sockaddr_un: a length byte, a family byte, then a 104-byte path.
private const val SOCKADDR_UN_SIZE = 106

fun socketPath(home: String): String = "$home/Library/Application Support/nikol/nikol.sock"

internal actual fun connectToNikol(home: String): Int = connectSocket(socketPath(home))

/** A descriptor connected to the socket at [path], whose writes never raise SIGPIPE. */
internal fun connectSocket(path: String): Int =
  connectSocket(path, SOCKADDR_UN_SIZE, listOf(SOCKADDR_UN_SIZE.toUByte(), AF_UNIX.toUByte())) { fcntl(it, F_SETNOSIGPIPE, 1) }
