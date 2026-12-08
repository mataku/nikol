package io.github.mataku.nikol.lens.server

import io.github.mataku.nikol.lens.protocol.MAX_LENSES

/**
 * Which worker runs which lens. A worker of a closed lens is kept and given to the next lens rather than ended:
 * on Kotlin/Native a thread that allocated Kotlin objects keeps about 100 KB after it ends, and a popup makes a lens each time it opens.
 * Used by the reader thread only.
 */
class LensRouter<W>(private val limit: Int = MAX_LENSES, private val newWorker: () -> W) {
  private val byLens = HashMap<Int, W>()
  private val idle = ArrayDeque<W>()
  private var made = 0

  val workers: Int get() = made

  /** The worker for a new [lens], or null when [limit] lenses run or the number is taken. */
  fun open(lens: Int): W? {
    if (lens in byLens) return null
    val worker = idle.removeFirstOrNull() ?: if (made < limit) newWorker().also { made++ } else return null
    byLens[lens] = worker
    return worker
  }

  fun workerOf(lens: Int): W? = byLens[lens]

  /** Frees [lens]'s worker for the next lens; frames sent to it after the close reach it after the close, in order. */
  fun close(lens: Int): W? = byLens.remove(lens)?.also { idle.addLast(it) }
}
