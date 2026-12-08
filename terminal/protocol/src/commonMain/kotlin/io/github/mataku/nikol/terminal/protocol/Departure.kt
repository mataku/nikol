package io.github.mataku.nikol.terminal.protocol

/** What the server does with its terminals when a connection ends. */
enum class Departure {
  /** The peer never said Hello, so it was never the app: the terminals stay as the last app left them, also when it did not keep them running. */
  NONE,

  /** The app asked to keep its programs running: they go on without it. */
  DETACH,

  /** The app left without keeping its programs, or the server is stopping: every program ends. */
  CLOSE,
}

fun departure(greeted: Boolean, keep: Boolean, stopping: Boolean): Departure = when {
  !greeted -> Departure.NONE
  keep && !stopping -> Departure.DETACH
  else -> Departure.CLOSE
}
