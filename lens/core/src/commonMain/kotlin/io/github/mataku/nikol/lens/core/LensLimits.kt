package io.github.mataku.nikol.lens.core

data class LensLimits(
  val loadMillis: Long = 2_000,
  val callMillis: Long = 500,
  val memoryBytes: Long = 64L * 1024 * 1024,
  val outputChars: Int = 64 * 1024,
  val replyChars: Int = 1024 * 1024,
)
