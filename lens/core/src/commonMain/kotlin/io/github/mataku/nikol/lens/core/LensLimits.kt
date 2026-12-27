package io.github.mataku.nikol.lens.core

data class LensLimits(
  val loadMillis: Long = 2_000,
  val callMillis: Long = 500,
  val memoryBytes: Long = 64L * 1024 * 1024,
  val outputChars: Int = 64 * 1024,
  val replyChars: Int = MAX_REPLY_CHARS,
)

/** The longest reply Nikol reads from a lens unless its limits say otherwise; the bootstrap does not keep a longer one to compare the next with. */
const val MAX_REPLY_CHARS = 1024 * 1024
