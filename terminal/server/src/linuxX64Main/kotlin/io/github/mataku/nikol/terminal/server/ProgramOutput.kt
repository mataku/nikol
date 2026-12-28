@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.terminal.server

import io.github.mataku.nikol.terminal.server.system.nikol_await_output
import io.github.mataku.nikol.terminal.server.system.nikol_pidfd_open
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned

// More than the kernel holds of a terminal's output (some 70 KB, at 4 KB a read), so that all the program wrote is read, and an end to what a program it left behind goes on writing.
private const val READS_AFTER_EXIT = 64

/** What the program [pid], a child not waited for yet, prints to the terminal behind [master]. */
internal class ProgramOutput(private val master: Int, pid: Int) {
  // Linux leaves the terminal open for whatever the program left behind, so its exit is waited for beside its output.
  private val exit = nikol_pidfd_open(pid)
  private var readsLeft = READS_AFTER_EXIT

  /** The count of bytes read into [buffer], 0 or less once the program ended. */
  fun read(buffer: ByteArray): Long {
    if (exit >= 0) {
      val answer = nikol_await_output(master, exit)
      if (answer == 0 || (answer == 2 && readsLeft-- <= 0)) return 0
    }
    return buffer.usePinned { platform.posix.read(master, it.addressOf(0), buffer.size.convert()) }
  }

  fun close() {
    if (exit >= 0) platform.posix.close(exit)
  }
}
