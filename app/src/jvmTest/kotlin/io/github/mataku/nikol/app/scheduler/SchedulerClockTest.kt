package io.github.mataku.nikol.app.scheduler

import io.github.mataku.nikol.app.state.AppState
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SchedulerClockTest {
  private val quarter = 15 * 60_000L
  private val nextQuarter = 1_000 * quarter

  // Held before the quarter until the timer has read the tasks, then moved onto it.
  // Not a clock running at the real pace from just before the quarter: on a loaded machine it passed the quarter before the timer was set, and the timer then waited for the quarter after.
  @Volatile private var time = nextQuarter - 150
  private val calendarRead = CountDownLatch(1)
  private val calendar = LocalCalendar { millis ->
    calendarRead.countDown()
    Moment(hour = 9, minute = (millis / 60_000 % 60).toInt(), weekday = 1)
  }
  private val fired = LinkedBlockingQueue<List<String>>()
  private val states = MutableStateFlow(AppState())
  private val clock = SchedulerClock(states, { fired += it }, now = { time }, calendar = calendar)

  @AfterTest
  fun close() = clock.close()

  private fun tasks(vararg tasks: ScheduledTask) {
    states.value = AppState(scheduler = SchedulerState(file = TaskFile.EMPTY.copy(tasks = tasks.toList())))
  }

  private fun task(name: String, enabled: Boolean = true) = ScheduledTask(name, enabled, "p", "~", "claude", Schedule.Every(15))

  @Test
  fun theEnabledTasksDueAtTheNextQuarterFireOnce() {
    tasks(task("a"), task("b", enabled = false), task("c"))
    assertTrue(calendarRead.await(5, TimeUnit.SECONDS), "the timer never read the tasks")
    time = nextQuarter
    assertEquals(listOf("a", "c"), fired.poll(5, TimeUnit.SECONDS))
  }
}
