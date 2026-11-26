package io.github.mataku.nikol.input

import kotlin.math.sign

class WheelRows {
  private var pending = 0f

  /** Positive [delta] scrolls down, toward newer output. */
  fun rows(delta: Float): Int {
    if (pending != 0f && delta.sign != pending.sign) pending = 0f
    pending += delta
    val whole = pending.toInt()
    pending -= whole
    return whole
  }
}
