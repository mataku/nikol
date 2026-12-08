package io.github.mataku.nikol.terminal.protocol

// Shared rather than set in each place: the app's libghostty-vt and the server's must agree, or a program would see different answers once the server answers.
object EngineSettings {
  const val SCROLLBACK_BYTES = 10_000_000L

  // Not the 10 MB default: a program that streams frames, such as a device screen, keeps the shown frame while the next arrives, and two window-sized frames pass 10 MB, so the shown one would be dropped and the screen would blink.
  const val IMAGE_STORAGE_BYTES = 64L * 1024 * 1024

  const val GRAPHEME_CLUSTER_MODE = 2027
}
