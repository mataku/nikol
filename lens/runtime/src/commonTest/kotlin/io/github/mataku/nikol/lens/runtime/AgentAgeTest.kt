package io.github.mataku.nikol.lens.runtime

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AgentAgeTest {
  private val minute = 60_000L
  private val hour = 60 * minute
  private val day = 24 * hour

  @Test
  fun anAgeUnderAMinuteShowsNothing() {
    assertEquals("", agentAge(since = 0, now = minute - 1))
  }

  @Test
  fun anAgeShowsItsLargestWholeUnit() {
    assertEquals(
      listOf("1m", "59m", "1h", "23h", "1d", "12d"),
      listOf(minute, hour - 1, hour, day - 1, day, 12 * day + 5 * hour).map { agentAge(since = 0, now = it) },
    )
  }

  @Test
  fun aClockThatWentBackShowsNothing() {
    assertEquals("", agentAge(since = 10 * minute, now = 0))
  }

  @Test
  fun theNextChangeIsWhenTheEarliestLabelTurns() {
    assertEquals(30_000L, untilAgeChanges(listOf(0L, 5 * hour), now = 5 * hour + 30 * minute + 30_000))
    assertEquals(minute, untilAgeChanges(listOf(10_000L), now = 10_000))
  }

  @Test
  fun aLabelInHoursIsCheckedEveryMinute() {
    assertEquals(minute, untilAgeChanges(listOf(0L), now = 2 * hour + 3 * minute))
    assertEquals(minute, untilAgeChanges(listOf(0L), now = 3 * day))
  }

  @Test
  fun aClockThatWentBackWaitsUntilTheFirstMinute() {
    assertEquals(minute, untilAgeChanges(listOf(10 * minute), now = 0))
  }

  @Test
  fun noAgesNeedNoTimer() {
    assertNull(untilAgeChanges(emptyList(), now = 0))
  }
}
