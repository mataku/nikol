package io.github.mataku.nikol.platform.process

import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.foreign.ValueLayout.JAVA_SHORT

// struct pollfd: the descriptor (4), the events asked for (2) and those that came (2).
private const val POLLFD_SIZE = 8L
private const val EVENTS_OFFSET = 4L
private const val CAME_OFFSET = 6L
private const val POLLIN: Short = 1

private val poll = linker.defaultLookup().function("poll", JAVA_INT, ADDRESS, JAVA_LONG, JAVA_INT)

// More than the kernel holds of a terminal's output (some 70 KB, at 4 KB a read), so that all the program wrote is read, and an end to what a program it left behind goes on writing.
private const val READS_AFTER_EXIT = 64

/** Reads from one thread. [exit] is the pidfd of the program, which this closes. */
internal class LinuxOutputWait(terminal: Int, private val exit: Int) : OutputWait {
  private var readsLeft = READS_AFTER_EXIT
  private val arena = Arena.ofConfined()
  private val waited = arena.allocate(POLLFD_SIZE * 2, 8).also {
    for ((index, descriptor) in listOf(terminal, exit).withIndex()) {
      it.set(JAVA_INT, index * POLLFD_SIZE, descriptor)
      it.set(JAVA_SHORT, index * POLLFD_SIZE + EVENTS_OFFSET, POLLIN)
    }
  }

  override fun await(): Boolean {
    while (true) {
      if (poll.invoke(waited, 2L, -1) as Int <= 0) continue
      if (!came(1)) return true
      // Looked at once more: the program may have written and ended between the looks at the two.
      return readsLeft-- > 0 && poll.invoke(waited, 1L, 0) as Int > 0 && came(0)
    }
  }

  // Also when there is only an error, which for the terminal the read then reports.
  private fun came(index: Long) = waited.get(JAVA_SHORT, index * POLLFD_SIZE + CAME_OFFSET) != 0.toShort()

  override fun close() {
    Libc.close.invoke(exit) as Int
    arena.close()
  }
}
