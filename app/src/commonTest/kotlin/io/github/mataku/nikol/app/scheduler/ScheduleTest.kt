package io.github.mataku.nikol.app.scheduler

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScheduleTest {
  private val minute = 60_000L
  private val quarter = 15 * minute
  private val day = 24 * 60 * minute

  // A calendar in UTC that starts on a Monday at 00:00 (1970-01-05).
  private val monday = 4 * day
  private val utc = LocalCalendar { millis ->
    val sinceMonday = millis - monday
    val minutes = (sinceMonday / minute).mod(7 * 24 * 60L)
    Moment(hour = (minutes / 60 % 24).toInt(), minute = (minutes % 60).toInt(), weekday = (minutes / (24 * 60)).toInt() + 1)
  }

  private fun at(dayIndex: Int, hour: Int, min: Int) = monday + dayIndex * day + hour * 60 * minute + min * minute

  @Test
  fun everyFiresOnTheQuartersItsIntervalDivides() {
    val half = Schedule.Every(30)
    assertTrue(half.isSlot(at(0, 9, 0), utc))
    assertTrue(half.isSlot(at(0, 9, 30), utc))
    assertFalse(half.isSlot(at(0, 9, 15), utc))
    assertTrue(Schedule.Every(60).isSlot(at(0, 10, 0), utc))
    assertFalse(Schedule.Every(60).isSlot(at(0, 10, 45), utc))
  }

  @Test
  fun dailyFiresOnlyAtItsTimeOnItsDays() {
    val weekdays = Schedule.Daily(9, 30, setOf(1, 2, 3, 4, 5))
    assertTrue(weekdays.isSlot(at(0, 9, 30), utc))
    assertFalse(weekdays.isSlot(at(5, 9, 30), utc))
    assertFalse(weekdays.isSlot(at(0, 9, 45), utc))
  }

  @Test
  fun nextFireIsTheFirstSlotAfterNow() {
    assertEquals(at(0, 9, 30), Schedule.Every(30).nextFire(at(0, 9, 1), utc))
    assertEquals(at(0, 10, 0), Schedule.Every(30).nextFire(at(0, 9, 30), utc))
    val saturday = Schedule.Daily(8, 0, setOf(6))
    assertEquals(at(5, 8, 0), saturday.nextFire(at(0, 12, 0), utc))
    assertEquals(at(12, 8, 0), saturday.nextFire(at(5, 8, 0), utc))
  }

  @Test
  fun nextWakeIsTheEarliestFireOfTheEnabledTasks() {
    val tasks = listOf(
      task("a", Schedule.Daily(9, 0, ALL_DAYS)),
      task("b", Schedule.Every(15), enabled = false),
      task("c", Schedule.Every(60)),
    )
    assertEquals(at(0, 9, 0), nextWake(tasks, at(0, 8, 20), utc))
  }

  @Test
  fun nothingIsAwaitedWithoutAnEnabledTask() {
    assertNull(nextWake(emptyList(), at(0, 8, 0), utc))
    assertNull(nextWake(listOf(task("a", Schedule.Every(15), enabled = false)), at(0, 8, 0), utc))
  }

  @Test
  fun aWakeFiresOnlyTheTasksDueInThatMinute() {
    val tasks = listOf(task("a", Schedule.Every(30)), task("b", Schedule.Every(60)), task("c", Schedule.Every(30), enabled = false))
    assertEquals(listOf("a"), dueTasks(tasks, at(0, 9, 30) + 20_000, utc).map { it.name })
    assertEquals(emptyList(), dueTasks(tasks, at(0, 9, 31), utc).map { it.name })
  }

  @Test
  fun theNextFireStepsOverAQuarterOfAnHour() {
    assertEquals(quarter, Schedule.Every(15).nextFire(at(0, 0, 0), utc)!! - at(0, 0, 0))
  }

  private fun task(name: String, schedule: Schedule, enabled: Boolean = true) =
    ScheduledTask(name, enabled, prompt = "p", folder = "~/src", agent = "claude", schedule = schedule)
}
