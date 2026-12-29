package io.github.mataku.nikol.app.scheduler

import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State

const val KEEP_RUNS = 5

// Longer than any start takes: a run that by then has shown no program and reported nothing, with its shell in front, never started.
const val START_GRACE_MILLIS = 60_000L

data class ScheduledRun(
  val task: String,
  val terminal: TerminalId,
  val startedAt: Long,
  val programSeen: Boolean = false,
  val endedAt: Long? = null,
) {
  // Ended only once a program has been seen in front: the shell is in front before the typed line starts the agent.
  fun foreground(isShell: Boolean, now: Long): ScheduledRun = when {
    endedAt != null -> this
    !isShell -> copy(programSeen = true)
    programSeen -> copy(endedAt = now)
    else -> this
  }
}

sealed interface FireDecision {
  data object Start : FireDecision

  data class EndThenStart(val terminal: TerminalId) : FireDecision

  /** The last run ended before any program showed, as when its folder is gone or its agent is not installed. */
  data class StartAfterFailed(val terminal: TerminalId) : FireDecision

  data class Skip(val reason: String) : FireDecision
}

fun liveRun(runs: List<ScheduledRun>, task: String): ScheduledRun? = runs.lastOrNull { it.task == task && it.endedAt == null }

// A live run that has not reported is not ended: it is an agent before its session starts, and every fire would cut it off.
fun fireDecision(live: ScheduledRun?, info: TerminalInfo?, now: Long): FireDecision {
  if (live == null || live.endedAt != null) return FireDecision.Start
  val records = info?.agent?.records?.values?.filter { !it.ended }.orEmpty()
  val neverStarted = !live.programSeen && records.isEmpty() && info?.foregroundIsShell != false && now - live.startedAt >= START_GRACE_MILLIS
  return when {
    neverStarted -> FireDecision.StartAfterFailed(live.terminal)
    records.any { it.state == State.BLOCKED } -> FireDecision.Skip("needs you")
    records.any { it.state == State.WORKING } -> FireDecision.Skip("working")
    records.isEmpty() -> FireDecision.Skip("running")
    else -> FireDecision.EndThenStart(live.terminal)
  }
}

fun runsToClose(runs: List<ScheduledRun>, task: String, keep: Int = KEEP_RUNS): List<TerminalId> =
  runs.filter { it.task == task && it.endedAt != null }.sortedByDescending { it.startedAt }.drop(keep).map { it.terminal }
