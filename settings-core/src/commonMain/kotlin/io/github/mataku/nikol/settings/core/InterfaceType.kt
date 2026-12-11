package io.github.mataku.nikol.settings.core

val INTERFACE_LETTER_SPACINGS = -5..10

// Fixed rather than scaled by one setting: the tab bar, the footer and the sidebar each have their own room for text, so a size that fits one spoils another.
// A lens sets the size of its own text with fontSize.
object InterfaceType {
  val body: Float = 13f
  val small: Float = 12f
  val note: Float = 11f
  val large: Float = 14f
  val close: Float = 15f
  val symbol: Float = 16f
}
