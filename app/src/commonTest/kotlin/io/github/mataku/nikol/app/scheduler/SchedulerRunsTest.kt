package io.github.mataku.nikol.app.scheduler

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
import kotlin.test.Test
import kotlin.test.assertEquals

class SchedulerRunsTest {
  private fun info(vararg states: State): TerminalInfo {
    var records = AgentRecords()
    states.forEachIndexed { i, state -> records = records.report(ProgramStatus(state, ProgramStatus.Kind.NONE, null, if (i == 0) "" else "child$i", "claude-code", "", ""), i.toLong()) }
    return TerminalInfo(agent = records)
  }

  private val live = ScheduledRun("a", TerminalId(1), startedAt = 0, programSeen = true)

  @Test
  fun aTaskWithNoLiveRunStarts() {
    assertEquals(FireDecision.Start, fireDecision(null, null, 0))
    assertEquals(FireDecision.Start, fireDecision(live.copy(endedAt = 5), info(State.WORKING), 0))
  }

  @Test
  fun aRunThatWorksOrWaitsOrHasNotReportedIsLeftAndTheFireSkipped() {
    assertEquals(FireDecision.Skip("working"), fireDecision(live, info(State.WORKING), 0))
    assertEquals(FireDecision.Skip("needs you"), fireDecision(live, info(State.IDLE, State.BLOCKED), 0))
    assertEquals(FireDecision.Skip("running"), fireDecision(live, info(), 0))
    assertEquals(FireDecision.Skip("running"), fireDecision(live, null, 0))
  }

  @Test
  fun aRunThatStoppedIsEndedBeforeTheNextStarts() {
    listOf(State.IDLE, State.DONE, State.ERROR).forEach {
      assertEquals(FireDecision.EndThenStart(TerminalId(1)), fireDecision(live, info(it), 0), it.name)
    }
  }

  @Test
  fun aRunThatShowedNoProgramAndReportedNothingForAMinuteNeverStarted() {
    val unseen = live.copy(programSeen = false)
    assertEquals(FireDecision.Skip("running"), fireDecision(unseen, info(), START_GRACE_MILLIS - 1))
    assertEquals(FireDecision.StartAfterFailed(TerminalId(1)), fireDecision(unseen, info(), START_GRACE_MILLIS))
    assertEquals(FireDecision.Skip("running"), fireDecision(unseen, TerminalInfo(foregroundIsShell = false), START_GRACE_MILLIS))
  }

  @Test
  fun aRunEndsWhenTheShellComesBackAfterItsProgram() {
    val started = ScheduledRun("a", TerminalId(1), startedAt = 0)
    assertEquals(started, started.foreground(isShell = true, now = 1))
    val seen = started.foreground(isShell = false, now = 2)
    assertEquals(started.copy(programSeen = true), seen)
    assertEquals(seen.copy(endedAt = 3), seen.foreground(isShell = true, now = 3))
    assertEquals(seen.copy(endedAt = 3), seen.copy(endedAt = 3).foreground(isShell = true, now = 9))
  }

  @Test
  fun onlyTheNewestFiveEndedRunsOfATaskAreKept() {
    val runs = (1..8).map { ScheduledRun(if (it == 4) "b" else "a", TerminalId(it), startedAt = it.toLong(), endedAt = if (it == 8) null else it + 10L) }
    assertEquals(listOf(TerminalId(1)), runsToClose(runs, "a"))
    assertEquals(emptyList(), runsToClose(runs, "b"))
  }

  @Test
  fun theLiveRunOfATaskIsItsNewestUnended() {
    val runs = listOf(ScheduledRun("a", TerminalId(1), 1, endedAt = 2), ScheduledRun("a", TerminalId(2), 3), ScheduledRun("b", TerminalId(3), 4))
    assertEquals(TerminalId(2), liveRun(runs, "a")?.terminal)
    assertEquals(null, liveRun(runs.take(1), "a"))
  }
}
