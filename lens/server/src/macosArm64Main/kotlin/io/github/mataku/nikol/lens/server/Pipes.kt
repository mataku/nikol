@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.lens.server

import io.github.mataku.nikol.lens.protocol.FRAME_HEADER_BYTES
import io.github.mataku.nikol.lens.protocol.Frame
import io.github.mataku.nikol.lens.protocol.FrameException
import io.github.mataku.nikol.lens.protocol.FrameKind
import io.github.mataku.nikol.lens.protocol.decodeFrameHeader
import io.github.mataku.nikol.lens.protocol.encodeFrame
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.posix.EINTR
import platform.posix.errno
import platform.posix.read
import platform.posix.write

/** The app closed its end of a pipe, or sent what no app sends: either way the server ends. */
class PipeEnded(message: String) : Exception(message)

class FrameInput(private val fd: Int) {
  fun read(): Frame {
    val header = try {
      decodeFrameHeader(readExactly(FRAME_HEADER_BYTES), readByApp = false)
    } catch (e: FrameException) {
      throw PipeEnded(e.message ?: "a bad frame")
    }
    return Frame(header.kind, header.lens, readExactly(header.length))
  }

  private fun readExactly(count: Int): ByteArray {
    val bytes = ByteArray(count)
    if (count == 0) return bytes
    var got = 0
    bytes.usePinned { pinned ->
      while (got < count) {
        val n = read(fd, pinned.addressOf(got), (count - got).convert()).toInt()
        if (n < 0 && errno == EINTR) continue
        if (n <= 0) throw PipeEnded("the app closed the pipe")
        got += n
      }
    }
    return bytes
  }
}

/** Written by every worker: one lock keeps their frames whole. */
class FrameOutput(private val fd: Int) {
  private val monitor = Monitor()

  fun write(kind: FrameKind, lens: Int, body: ByteArray) {
    val bytes = encodeFrame(kind, lens, body)
    monitor.locked {
      var sent = 0
      bytes.usePinned { pinned ->
        while (sent < bytes.size) {
          val n = write(fd, pinned.addressOf(sent), (bytes.size - sent).convert()).toInt()
          if (n < 0 && errno == EINTR) continue
          if (n <= 0) throw PipeEnded("the app closed the pipe")
          sent += n
        }
      }
    }
  }
}
