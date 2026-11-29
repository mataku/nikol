package io.github.mataku.nikol.cli

/** Bytes gathered from reads, in a buffer that doubles, so that gathering n bytes copies O(n) rather than O(n²). */
class Bytes {
  private var buffer = ByteArray(INITIAL_SIZE)

  var size = 0
    private set

  fun add(chunk: ByteArray, count: Int) {
    if (size + count > buffer.size) buffer = buffer.copyOf(maxOf(buffer.size * 2, size + count))
    chunk.copyInto(buffer, size, 0, count)
    size += count
  }

  /** The index of the first [byte] at or after [from], or -1. */
  fun indexOf(byte: Byte, from: Int = 0): Int {
    for (i in from until size) if (buffer[i] == byte) return i
    return -1
  }

  fun toByteArray(end: Int = size): ByteArray = buffer.copyOf(end)

  private companion object {
    const val INITIAL_SIZE = 8192
  }
}
