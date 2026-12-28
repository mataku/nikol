@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.terminal.server

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.posix.O_APPEND
import platform.posix.O_CLOEXEC
import platform.posix.O_CREAT
import platform.posix.O_NOFOLLOW
import platform.posix.O_NONBLOCK
import platform.posix.O_TRUNC
import platform.posix.O_WRONLY
import platform.posix.open
import platform.posix.strerror
import platform.posix.write
import kotlin.concurrent.AtomicInt

/** The most a server writes to its log in one run, so that a failure repeated for days cannot fill the disk. */
private const val MAX_LOG_BYTES = 256 * 1024

/** The file in the server's folder that holds what went wrong while it ran. */
const val LOG_FILE = "log"

// The server's own output goes to /dev/null, since anything printed while a PTY held descriptors 0 to 2 would show in a tab, so a failure is only seen here.
object ServerLog {
  private val fd = AtomicInt(-1)
  private val written = AtomicInt(0)

  /** Starts the log in [folder] afresh, once the server holds the folder, so that it tells of this server only. */
  fun open(folder: String) {
    // Without a reader, a FIFO put in its place makes the open fail rather than wait.
    val opened = open("$folder/$LOG_FILE", O_WRONLY or O_CREAT or O_TRUNC or O_APPEND or O_NOFOLLOW or O_NONBLOCK or O_CLOEXEC, "600".toUShort(8))
    written.value = 0
    fd.value = opened
  }

  /** Writes [line] as one line of the log, with its line breaks and control characters written out, since a folder's name can hold them. */
  fun write(line: String) {
    val target = fd.value
    if (target < 0 || written.value >= MAX_LOG_BYTES) return
    val bytes = "nikol-terminal-server: ${oneLogLine(line)}\n".encodeToByteArray()
    while (true) {
      val now = written.value
      val after = reserved(now, bytes.size, MAX_LOG_BYTES) ?: return
      if (written.compareAndSet(now, after)) break
    }
    bytes.usePinned { write(target, it.addressOf(0), bytes.size.convert()) }
  }
}

/** The count of bytes written once a line of [size] is added to [written], or null when it would pass [most]; it never passes [most], so it cannot wrap. */
internal fun reserved(written: Int, size: Int, most: Int): Int? = if (size > most - written) null else written + size

/** [line] with each line break and control character written out as `\n` or `\xNN`, so that it stays one line of the log. */
internal fun oneLogLine(line: String): String = buildString(line.length) {
  for (char in line) {
    when {
      char == '\n' -> append("\\n")
      char == '\r' -> append("\\r")
      char == '\t' -> append("\\t")
      char.code < 0x20 || char.code == 0x7f -> append("\\x").append(char.code.toString(16).padStart(2, '0'))
      else -> append(char)
    }
  }
}

/** The system's words for the error number [code]. */
fun errorText(code: Int): String = strerror(code)?.toKString() ?: "error $code"
