package io.github.mataku.nikol.app.scheduler

private const val MINUTE = 60_000L
private const val QUARTER = 15 * MINUTE

// Eight days of quarters reach the same weekday again even when a clock change skips the hour on the way.
private const val MAX_QUARTERS = 8 * 24 * 4

val ALL_DAYS: Set<Int> = (1..7).toSet()
val INTERVALS: List<Int> = listOf(15, 30, 60)
val QUARTERS: List<Int> = listOf(0, 15, 30, 45)

data class Moment(val hour: Int, val minute: Int, val weekday: Int, val day: Long = 0)

fun interface LocalCalendar {
  fun at(millis: Long): Moment
}

sealed interface Schedule {
  fun isSlot(millis: Long, calendar: LocalCalendar): Boolean

  data class Every(val minutes: Int) : Schedule {
    override fun isSlot(millis: Long, calendar: LocalCalendar): Boolean = calendar.at(millis).minute % minutes == 0
  }

  data class Daily(val hour: Int, val minute: Int, val days: Set<Int>) : Schedule {
    override fun isSlot(millis: Long, calendar: LocalCalendar): Boolean {
      val moment = calendar.at(millis)
      return moment.hour == hour && moment.minute == minute && moment.weekday in days
    }
  }
}

fun Schedule.nextFire(now: Long, calendar: LocalCalendar): Long? {
  var slot = now - now.mod(QUARTER) + QUARTER
  repeat(MAX_QUARTERS) {
    if (isSlot(slot, calendar)) return slot
    slot += QUARTER
  }
  return null
}

fun nextWake(tasks: List<ScheduledTask>, now: Long, calendar: LocalCalendar): Long? =
  tasks.filter { it.enabled }.mapNotNull { it.schedule.nextFire(now, calendar) }.minOrNull()

fun dueTasks(tasks: List<ScheduledTask>, at: Long, calendar: LocalCalendar): List<ScheduledTask> {
  val start = at - at.mod(MINUTE)
  if (at.mod(QUARTER) >= MINUTE) return emptyList()
  return tasks.filter { it.enabled && it.schedule.isSlot(start, calendar) }
}
