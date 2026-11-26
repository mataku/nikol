package io.github.mataku.nikol.input

import kotlin.test.Test
import kotlin.test.assertEquals

class WheelRowsTest {
  private val wheel = WheelRows()

  @Test
  fun wholeStepsBecomeRows() {
    assertEquals(3, wheel.rows(3f))
    assertEquals(-2, wheel.rows(-2f))
  }

  @Test
  fun smallTrackpadStepsAddUpToARow() {
    assertEquals(0, wheel.rows(0.4f))
    assertEquals(0, wheel.rows(0.4f))
    assertEquals(1, wheel.rows(0.4f))
    assertEquals(0, wheel.rows(0.1f))
  }

  @Test
  fun reversingDropsWhatWasLeftOver() {
    wheel.rows(0.9f)
    assertEquals(0, wheel.rows(-0.5f))
    assertEquals(-1, wheel.rows(-0.5f))
  }
}
