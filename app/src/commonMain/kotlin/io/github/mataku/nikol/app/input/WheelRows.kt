package io.github.mataku.nikol.app.input

import kotlin.math.sign

class WheelRows {
  private var pending = 0f

  /** Positive [delta] scrolls down, toward newer output. */
  fun rows(delta: Float): Int {
    if (delta == 0f || !delta.isFinite()) return 0
    // macOS sends events with no vertical movement in the middle of a trackpad scroll; treating them as a reversal dropped the tenths a slow scroll adds up.
    if (pending != 0f && delta.sign != pending.sign) pending = 0f
    pending += delta
    val whole = pending.toInt()
    pending -= whole
    return whole
  }
}
