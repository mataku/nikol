@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.cli

import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.AF_UNIX
import platform.posix.SIGPIPE
import platform.posix.SIG_IGN
import platform.posix.signal

// Linux's sockaddr_un: a family of two bytes, the low one first, then a 108-byte path.
private const val SOCKADDR_UN_SIZE = 110

// Nikol runs on macOS only, and on Linux only its tests answer at the socket, which is where the app's SocketPlatform puts it there.
// Without one, saying so beats "is Nikol running?".
@Suppress("PlatformPath")
internal actual fun connectToNikol(home: String): Int = try {
  connectSocket("$home/Library/Application Support/nikol/nikol.sock", SOCKADDR_UN_SIZE, listOf(AF_UNIX.toUByte(), 0u)) {
    // Linux cannot turn SIGPIPE off for one socket.
    signal(SIGPIPE, SIG_IGN)
  }
} catch (e: TransportException) {
  throw CliException("the agent commands need Nikol, which runs on macOS only; on Linux, nikol checks a config folder with \"lens lint\" and \"settings lint\" (${e.message})")
}
