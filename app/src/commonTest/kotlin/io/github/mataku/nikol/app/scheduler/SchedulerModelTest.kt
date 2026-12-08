package io.github.mataku.nikol.app.scheduler

import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SchedulerModelTest {
  private val minute = 60_000L

  // Day 0 is a Monday; every minute is counted from its midnight.
  private val calendar = LocalCalendar { millis ->
    val minutes = millis / minute
    Moment((minutes / 60 % 24).toInt(), (minutes % 60).toInt(), (minutes / (24 * 60) % 7).toInt() + 1, minutes / (24 * 60))
  }

  private fun at(day: Int, hour: Int, min: Int) = ((day * 24 + hour) * 60 + min) * minute

  @Test
  fun schedulesReadAsTheUserWouldSayThem() {
    assertEquals("every 30 min", Schedule.Every(30).text())
    assertEquals("daily 09:30", Schedule.Daily(9, 30, ALL_DAYS).text())
    assertEquals("weekdays 08:00", Schedule.Daily(8, 0, (1..5).toSet()).text())
    assertEquals("weekends 10:15", Schedule.Daily(10, 15, setOf(6, 7)).text())
    assertEquals("Mon Wed 07:45", Schedule.Daily(7, 45, setOf(3, 1)).text())
  }

  @Test
  fun aTimeTodayShowsTheClockAndAnotherDayItsWeekday() {
    assertEquals("09:30", clockText(at(0, 9, 30), at(0, 12, 0), calendar))
    assertEquals("Tue 09:30", clockText(at(1, 9, 30), at(0, 12, 0), calendar))
  }

  @Test
  fun aTaskShowsItsNextFireItsLiveRunAndItsRunsNewestFirst() {
    val task = ScheduledTask("review", true, "p", "~", "claude", Schedule.Every(30))
    val runs = listOf(
      ScheduledRun("review", TerminalId(1), at(0, 9, 0), programSeen = true, endedAt = at(0, 9, 10)),
      ScheduledRun("review", TerminalId(2), at(0, 9, 30), programSeen = true),
    )
    val state = AppState(
      terminals = mapOf(TerminalId(1) to TerminalInfo(), TerminalId(2) to TerminalInfo()),
      workspaces = listOf(Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1)), Tab(TabId(2), TerminalId(2))), TabId(1))),
      scheduler = SchedulerState(file = TaskFile.EMPTY.copy(tasks = listOf(task)), runs = runs),
    )
    val row = state.schedulerModel("~/.config/nikol/scheduled-tasks.json", at(0, 9, 40), calendar).tasks.single()
    assertEquals("10:00", row.next)
    assertEquals("running", row.status)
    assertEquals(listOf(TabId(2), TabId(1)), row.runs.map { it.tab })
    assertEquals(listOf("running", "ended 09:10"), row.runs.map { it.state })
  }

  @Test
  fun aTaskThatDidNotStartSaysWhyAndAnUnreadableFileStopsEditing() {
    val task = ScheduledTask("review", false, "p", "~", "claude", Schedule.Every(30))
    val state = AppState(
      scheduler = SchedulerState(
        file = TaskFile.EMPTY.copy(tasks = listOf(task)),
        readFailure = "unreadable",
        fired = mapOf("review" to Fired(FireOutcome.FAILED, at(0, 9, 0), "no agent")),
      ),
    )
    val model = state.schedulerModel("path", at(0, 9, 40), calendar)
    val row = model.tasks.single()
    assertEquals("off", row.next)
    assertEquals("did not start: no agent", row.status)
    assertTrue(row.failed)
    assertFalse(model.canEdit)
    assertEquals(listOf("unreadable"), model.problems)
  }
}
