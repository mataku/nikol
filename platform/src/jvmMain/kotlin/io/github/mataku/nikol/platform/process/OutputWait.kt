package io.github.mataku.nikol.platform.process

interface OutputWait : AutoCloseable {
  /** Blocks until the terminal can be read; false when its program ended and all it wrote was read. */
  fun await(): Boolean
}
