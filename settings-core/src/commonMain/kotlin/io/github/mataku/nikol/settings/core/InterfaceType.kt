package io.github.mataku.nikol.settings.core

val INTERFACE_FONT_SIZES = 10..18

const val DEFAULT_INTERFACE_FONT_SIZE = 13

val INTERFACE_LETTER_SPACINGS = -5..10

// Ratios rather than fixed offsets from the body, so that headings and notes keep their balance with the body at every size.
data class InterfaceType(val bodySize: Int) {
  val body: Float get() = scaled(13)
  val small: Float get() = scaled(12)
  val note: Float get() = scaled(11)
  val large: Float get() = scaled(14)
  val close: Float get() = scaled(15)
  val symbol: Float get() = scaled(16)

  private fun scaled(designed: Int): Float = bodySize * designed / DEFAULT_INTERFACE_FONT_SIZE.toFloat()
}
