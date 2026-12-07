package io.github.mataku.nikol.scheduler

import io.github.mataku.nikol.state.AppState
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SchedulerClockTest {
  private val quarter = 15 * 60_000L

  // The clock starts 150 ms before a quarter hour and runs at the real pace from there.
  private val start = System.currentTimeMillis()
  private val offset = 1_000 * quarter - 150 - start
  private val calendar = LocalCalendar { millis -> Moment(hour = 9, minute = (millis / 60_000 % 60).toInt(), weekday = 1) }
  private val fired = LinkedBlockingQueue<List<String>>()
  private val states = MutableStateFlow(AppState())
  private val clock = SchedulerClock(states, { fired += it }, now = { System.currentTimeMillis() + offset }, calendar = calendar)

  @AfterTest
  fun close() = clock.close()

  private fun tasks(vararg tasks: ScheduledTask) {
    states.value = AppState(scheduler = SchedulerState(file = TaskFile.EMPTY.copy(tasks = tasks.toList())))
  }

  private fun task(name: String, enabled: Boolean = true) = ScheduledTask(name, enabled, "p", "~", "claude", Schedule.Every(15))

  @Test
  fun theEnabledTasksDueAtTheNextQuarterFireOnce() {
    tasks(task("a"), task("b", enabled = false), task("c"))
    assertEquals(listOf("a", "c"), fired.poll(5, TimeUnit.SECONDS))
  }
}
