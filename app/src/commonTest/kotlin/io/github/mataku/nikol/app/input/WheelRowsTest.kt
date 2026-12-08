package io.github.mataku.nikol.app.input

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
  fun stepsWithoutVerticalMovementKeepWhatHasAddedUp() {
    repeat(9) {
      assertEquals(0, wheel.rows(-0.1f))
      assertEquals(0, wheel.rows(0f))
    }
    assertEquals(-1, wheel.rows(-0.1f))
  }

  @Test
  fun tenTenthsMakeARowInEitherDirection() {
    assertEquals(1, (1..10).sumOf { wheel.rows(0.1f) })
    assertEquals(-3, (1..30).sumOf { wheel.rows(-0.1f) })
  }

  @Test
  fun stepsThatAreNotNumbersAreIgnored() {
    assertEquals(0, wheel.rows(Float.POSITIVE_INFINITY))
    assertEquals(0, wheel.rows(Float.NaN))
    assertEquals(1, wheel.rows(1f))
  }

  @Test
  fun reversingDropsWhatWasLeftOver() {
    wheel.rows(0.9f)
    assertEquals(0, wheel.rows(-0.5f))
    assertEquals(-1, wheel.rows(-0.5f))
  }
}
