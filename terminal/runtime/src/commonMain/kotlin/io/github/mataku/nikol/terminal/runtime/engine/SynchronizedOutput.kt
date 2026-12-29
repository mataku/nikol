package io.github.mataku.nikol.terminal.runtime.engine

// A timeout as in Ghostty: a program that sets mode 2026 and dies or forgets to reset it must not freeze the view.
class SynchronizedOutput(private val timeoutNanos: Long = 1_000_000_000L) {
  private var since: Long? = null

  /** Whether the view should be told about output that arrived at [now]. */
  fun output(syncing: Boolean, now: Long): Boolean {
    if (!syncing) {
      since = null
      return true
    }
    val start = since ?: now.also { since = it }
    return now - start >= timeoutNanos
  }

  /** When output held since the update began must be shown even if the program stays silent. */
  val deadline: Long? get() = since?.plus(timeoutNanos)
}
