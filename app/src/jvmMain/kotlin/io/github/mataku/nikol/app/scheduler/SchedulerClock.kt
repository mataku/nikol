package io.github.mataku.nikol.app.scheduler

import io.github.mataku.nikol.app.state.AppState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit.MILLISECONDS

private const val MINUTE = 60_000L

// The timer counts time the Mac is awake, and Java is not told when the clock or the time zone is set, so a wait longer than this could end far from its time; a wake is told (rearm).
private const val MAX_WAIT_MILLIS = 60 * MINUTE

val systemCalendar = LocalCalendar { millis ->
  val time = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
  Moment(time.hour, time.minute, time.dayOfWeek.value, time.toLocalDate().toEpochDay())
}

/** One timer for the next fire of any enabled task, and none while no task is enabled; [fire] gets the names due. */
class SchedulerClock(
  states: Flow<AppState>,
  private val fire: (List<String>) -> Unit,
  private val now: () -> Long = System::currentTimeMillis,
  private val calendar: LocalCalendar = systemCalendar,
) : AutoCloseable {
  private val executor = Executors.newSingleThreadScheduledExecutor { Thread(it, "nikol-scheduler").apply { isDaemon = true } }
  // Collected where the state changes, so that the timer's thread wakes only when the tasks change rather than on every change of state.
  private val scope = CoroutineScope(Dispatchers.Unconfined)
  private var tasks: List<ScheduledTask> = emptyList()
  private var timer: ScheduledFuture<*>? = null
  private var firedMinute = -1L

  init {
    scope.launch {
      states.map { it.scheduler.file.tasks }.distinctUntilChanged().collect { next ->
        executor.execute {
          tasks = next
          arm()
        }
      }
    }
  }

  fun rearm() = executor.execute(::arm)

  private fun arm() {
    timer?.cancel(false)
    timer = null
    val at = nextWake(tasks, now(), calendar) ?: return
    timer = executor.schedule(::ring, (at - now()).coerceIn(0, MAX_WAIT_MILLIS), MILLISECONDS)
  }

  // Checked against the clock rather than trusted: a timer that ends early fires nothing and is set again, and two in one minute fire once.
  private fun ring() {
    val at = now()
    val minute = at / MINUTE
    val due = if (minute == firedMinute) emptyList() else dueTasks(tasks, at, calendar)
    if (due.isNotEmpty()) {
      firedMinute = minute
      fire(due.map { it.name })
    }
    arm()
  }

  override fun close() {
    scope.cancel()
    executor.shutdownNow()
  }
}
