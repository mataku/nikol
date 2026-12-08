package io.github.mataku.nikol.lens.runtime

/** Runs the terminals that lenses put in their trees; the app gives it, since a terminal is the app's own. */
interface TerminalHost {
  /** Keeps the lens's terminals named in [ids], starts the new ones and ends the rest; [onStarted] gets each new one's id and tty. */
  fun retain(lens: String, ids: Set<String>, onStarted: (id: String, tty: String) -> Unit = { _, _ -> })
}
