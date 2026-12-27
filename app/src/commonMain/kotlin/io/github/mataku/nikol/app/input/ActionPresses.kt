package io.github.mataku.nikol.app.input

/**
 * Tells a press of an action's key from the repeats of a key held down, by when each asks for the action: [millis] is a clock that only goes forward.
 * A held key asks again and again, each run a process of its own and whatever the action does done once more, such as a branch created or a push.
 */
class ActionPresses(private val millis: () -> Long) {
  private val last = HashMap<String, Long>()

  /** Whether this asking for the action [id] is a press of its own, and not one of a run of askings that began with one. */
  fun isPress(id: String): Boolean {
    val now = millis()
    // Kept for the last few actions only: the ids come from the user's bindings, of which there are few, but nothing here bounds them otherwise.
    if (last.size >= MAX_KEPT && id !in last) last.clear()
    val before = last.put(id, now)
    // Measured from the asking before, not from the first: the repeats come closer together than the pause before the first of them, so a key held for a minute stays one press.
    return before == null || now - before >= REPEAT_MILLIS
  }

  private companion object {
    // Longer than the pause before a held key repeats as macOS ships (under 400 ms) and as most users set it; one who set it longer gets one more run from a key held down.
    const val REPEAT_MILLIS = 600L
    const val MAX_KEPT = 64
  }
}
