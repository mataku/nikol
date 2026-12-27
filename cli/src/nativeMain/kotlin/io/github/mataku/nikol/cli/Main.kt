@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.cli

import io.github.mataku.nikol.lens.core.LensLintFiles
import io.github.mataku.nikol.lens.core.LensLoader
import io.github.mataku.nikol.settings.core.SettingsLintFiles
import io.github.mataku.nikol.agent.protocol.MAX_PROMPT_KIB
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.ptr
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.posix.CLOCK_MONOTONIC
import platform.posix.EINTR
import platform.posix.clock_gettime
import platform.posix.timespec
import platform.posix.usleep
import platform.posix.O_RDONLY
import platform.posix.PATH_MAX
import platform.posix.close
import platform.posix.errno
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
private const val MAX_FILE_BYTES = MAX_PROMPT_KIB * 1024L

object PosixPlatform : CliPlatform {
  override fun cwd(): String = memScoped {
    val buffer = allocArray<ByteVar>(PATH_MAX)
    getcwd(buffer, PATH_MAX.convert())?.toKString() ?: throw TransportException(errnoMessage("getcwd"))
  }

  override fun home(): String = getenv("HOME")?.toKString().orEmpty()

  override fun env(name: String): String? = getenv(name)?.toKString()

  override val lensFiles: LensLintFiles get() = PosixLintFiles

  override val lensLoader: LensLoader = QuickJsLensLoader(home = home())

  override val settingsFiles: SettingsLintFiles get() = PosixLintFiles

  override fun realpath(path: String): String? = memScoped {
    val buffer = allocArray<ByteVar>(PATH_MAX)
    platform.posix.realpath(path, buffer)?.toKString()
  }

  override fun readFile(path: String): String? {
    val fd = open(path, O_RDONLY)
    if (fd < 0) return null
    return try {
      readAll(fd, MAX_FILE_BYTES)?.decodeToString()
    } finally {
      close(fd)
    }
  }

  override fun readStdin(): String? = readAll(0, MAX_FILE_BYTES)?.decodeToString()

  override fun request(line: String): String {
    val fd = connectToNikol(home())
    try {
      writeAll(fd, (line + "\n").encodeToByteArray())
      return readLine(fd)
    } catch (e: TransportException) {
      throw TransportException(e.message.orEmpty(), sent = true)
    } finally {
      close(fd)
    }
  }

  override fun nowMillis(): Long = memScoped {
    val time = alloc<timespec>()
    clock_gettime(CLOCK_MONOTONIC.convert(), time.ptr)
    time.tv_sec * 1000 + time.tv_nsec / 1_000_000
  }

  override fun sleep(millis: Long) {
    // For the retry while Nikol is closed: nothing tells a command that it opened again, and the caller says how long is short enough to wait.
    @Suppress("SleepCall") usleep((millis * 1000).convert())
  }

  internal fun readAll(fd: Int, maxBytes: Long): ByteArray? {
    val result = Bytes()
    val chunk = ByteArray(READ_CHUNK)
    while (true) {
      val count = chunk.usePinned { read(fd, it.addressOf(0), chunk.size.convert()) }.toInt()
      if (count < 0) {
        if (errno == EINTR) continue
        return null
      }
      if (count == 0) return result.toByteArray()
      result.add(chunk, count)
      if (result.size > maxBytes) return null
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
    val result = Bytes()
    val chunk = ByteArray(READ_CHUNK)
    while (true) {
      val count = chunk.usePinned { read(fd, it.addressOf(0), chunk.size.convert()) }.toInt()
      if (count < 0) {
        if (errno == EINTR) continue
        throw TransportException(errnoMessage("read"))
      }
      if (count == 0) throw TransportException("Nikol closed the connection")
      val from = result.size
      result.add(chunk, count)
      val newline = result.indexOf('\n'.code.toByte(), from)
      if (newline >= 0) return result.toByteArray(newline).decodeToString()
    }
  }
}

/** A descriptor connected to the socket of the Nikol that runs for the user whose home folder is [home]. */
internal expect fun connectToNikol(home: String): Int

internal fun errnoMessage(prefix: String): String = "$prefix: ${strerror(errno)?.toKString()}"
