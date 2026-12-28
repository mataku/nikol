@file:OptIn(ExperimentalForeignApi::class)

package io.github.mataku.nikol.terminal.server

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned

/** What the program [pid], a child not waited for yet, prints to the terminal behind [master]. */
internal class ProgramOutput(private val master: Int, @Suppress("unused") private val pid: Int) {
  /** The count of bytes read into [buffer], 0 or less once the program ended: macOS then takes the terminal from every process that still holds it. */
  fun read(buffer: ByteArray): Long = buffer.usePinned { platform.posix.read(master, it.addressOf(0), buffer.size.convert()) }

  fun close() = Unit
}
