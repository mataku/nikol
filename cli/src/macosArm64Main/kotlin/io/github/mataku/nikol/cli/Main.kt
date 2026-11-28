@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.cli

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.posix.AF_UNIX
import platform.posix.EINTR
import platform.posix.F_SETNOSIGPIPE
import platform.posix.O_RDONLY
import platform.posix.PATH_MAX
import platform.posix.SOCK_STREAM
import platform.posix.close
import platform.posix.connect
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.fputs
import platform.posix.getcwd
import platform.posix.getenv
import platform.posix.open
import platform.posix.read
import platform.posix.stderr
import platform.posix.strerror
import platform.posix.write
import kotlin.system.exitProcess

fun main(args: Array<String>) {
  exitProcess(run(args.toList(), PosixPlatform, ::println) { fputs(it + "\n", stderr) })
}

private const val READ_CHUNK = 65536
private const val MAX_FILE_BYTES = 8 * 1024 * 1024

// macOS's sockaddr_un: a length byte, a family byte, then a 104-byte path.
private const val SOCKADDR_UN_SIZE = 106
private const val SUN_PATH_CAPACITY = 104

object PosixPlatform : CliPlatform {
  override fun cwd(): String = memScoped {
    val buffer = allocArray<ByteVar>(PATH_MAX)
    getcwd(buffer, PATH_MAX.convert())?.toKString() ?: throw TransportException(errnoMessage("getcwd"))
  }

  override fun home(): String = getenv("HOME")?.toKString().orEmpty()

  override fun realpath(path: String): String? = memScoped {
    val buffer = allocArray<ByteVar>(PATH_MAX)
    platform.posix.realpath(path, buffer)?.toKString()
  }

  override fun readFile(path: String): String? {
    val fd = open(path, O_RDONLY)
    if (fd < 0) return null
    return try {
      readAll(fd)?.decodeToString()
    } finally {
      close(fd)
    }
  }

  override fun readStdin(): String = readAll(0)?.decodeToString().orEmpty()

  override fun request(socket: String, line: String): String {
    val bytes = socket.encodeToByteArray()
    if (bytes.size >= SUN_PATH_CAPACITY) throw TransportException("socket path is too long")
    val fd = platform.posix.socket(AF_UNIX, SOCK_STREAM, 0)
    if (fd < 0) throw TransportException(errnoMessage("socket"))
    try {
      fcntl(fd, F_SETNOSIGPIPE, 1)
      val connected = memScoped {
        val address = allocArray<UByteVar>(SOCKADDR_UN_SIZE)
        for (i in 0 until SOCKADDR_UN_SIZE) address[i] = 0u
        address[0] = SOCKADDR_UN_SIZE.toUByte()
        address[1] = AF_UNIX.toUByte()
        for (i in bytes.indices) address[2 + i] = bytes[i].toUByte()
        connect(fd, address.reinterpret<platform.posix.sockaddr>(), SOCKADDR_UN_SIZE.convert())
      }
      if (connected != 0) throw TransportException(errnoMessage("connect"))
      writeAll(fd, (line + "\n").encodeToByteArray())
      return readLine(fd)
    } finally {
      close(fd)
    }
  }

  private fun readAll(fd: Int): ByteArray? {
    var result = ByteArray(0)
    val chunk = ByteArray(READ_CHUNK)
    while (true) {
      val count = chunk.usePinned { read(fd, it.addressOf(0), chunk.size.convert()) }.toInt()
      if (count < 0) {
        if (errno == EINTR) continue
        return null
      }
      if (count == 0) return result
      result += chunk.copyOfRange(0, count)
      if (result.size > MAX_FILE_BYTES) return null
    }
  }

  private fun writeAll(fd: Int, data: ByteArray) {
    var offset = 0
    data.usePinned { pinned ->
      while (offset < data.size) {
        val written = write(fd, pinned.addressOf(offset), (data.size - offset).convert()).toInt()
        if (written < 0) {
          if (errno == EINTR) continue
          throw TransportException(errnoMessage("write"))
        }
        offset += written
      }
    }
  }

  private fun readLine(fd: Int): String {
    var result = ByteArray(0)
    val chunk = ByteArray(READ_CHUNK)
    while (true) {
      val count = chunk.usePinned { read(fd, it.addressOf(0), chunk.size.convert()) }.toInt()
      if (count < 0) {
        if (errno == EINTR) continue
        throw TransportException(errnoMessage("read"))
      }
      if (count == 0) throw TransportException("nikol closed the connection")
      val newline = (0 until count).firstOrNull { chunk[it] == '\n'.code.toByte() }
      if (newline != null) return (result + chunk.copyOfRange(0, newline)).decodeToString()
      result += chunk.copyOfRange(0, count)
    }
  }

  private fun errnoMessage(prefix: String): String = "$prefix: ${strerror(errno)?.toKString()}"
}
