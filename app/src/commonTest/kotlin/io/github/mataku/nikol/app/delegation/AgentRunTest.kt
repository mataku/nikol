package io.github.mataku.nikol.app.delegation

import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull

class AgentRunTest {
  private val started = AgentRun(RunId(1), "codex", TabId(2), TerminalId(3), "/runs/1", reportsStatus = true, phaseSince = 1_000)

  private fun status(state: State, id: String = "") = ProgramStatus(state, ProgramStatus.Kind.NONE, null, id, "codex", "", "")

  private fun AgentRun.outcome(now: Long, alive: Boolean = true, resultSince: Long? = null) = runOutcome(this, alive, resultSince, now)

  private val working = started.foreground(isShell = false, now = 2_000).reported(status(State.WORKING), order = 5, now = 3_000)

  @Test
  fun aWorkerIsIdleOnceItReportsDoneOrFailsOrItsAgentLeft() {
    assertTrue(working.reported(status(State.DONE), order = 6, now = 4_000).idle)
    assertTrue(working.reported(status(State.ERROR), order = 6, now = 4_000).idle)
    assertTrue(working.foreground(isShell = true, now = 4_000).idle)
    assertTrue(started.copy(restored = true).idle)
  }

  @Test
  fun aWorkerThatWorksWaitsOrAsksIsNotIdle() {
    assertFalse(started.idle)
    assertFalse(working.idle)
    assertFalse(working.reported(status(State.BLOCKED), order = 6, now = 4_000).idle)
    assertFalse(working.reported(status(State.DONE), order = 6, now = 4_000).asked("String or number?").idle)
    assertFalse(working.reported(status(State.DONE), order = 6, now = 4_000).sent(now = 5_000).idle)
    assertFalse(started.copy(restored = true).foreground(isShell = false, now = 2_000).reported(status(State.WORKING), order = 5, now = 3_000).idle)
  }

  @Test
  fun waitsWhileTheShellStillHasTheForegroundAfterStart() {
    assertNull(started.foreground(isShell = true, now = 1_500).outcome(now = 20_000))
  }

  @Test
  fun endsWhenTheAgentNeverStarts() {
    assertEquals(RunOutcome.Ended, started.outcome(now = 1_000 + AGENT_START_LIMIT_MILLIS))
  }

  @Test
  fun asksForAttentionWhenTheAgentStaysSilentAfterStarting() {
    val silent = started.foreground(isShell = false, now = 2_000)
    assertNull(silent.outcome(now = 2_000 + SILENT_START_MILLIS - 1))
    assertEquals(RunOutcome.Attention("silent:2000"), silent.outcome(now = 2_000 + SILENT_START_MILLIS))
  }

  @Test
  fun anAgentThatReportsNothingIsNeverCalledSilent() {
    val quiet = started.copy(reportsStatus = false).foreground(isShell = false, now = 2_000)
    assertNull(quiet.outcome(now = 600_000))
  }

  @Test
  fun theFirstReportMovesTheRunToWorking() {
    assertEquals(RunPhase.WORKING, working.phase)
    assertNull(working.outcome(now = 600_000))
  }

  @Test
  fun blockedAsksForAttentionUnderAKeyOfItsReport() {
    val blocked = working.reported(status(State.BLOCKED), order = 6, now = 4_000)
    assertEquals(RunOutcome.Attention("blocked:6"), blocked.outcome(now = 4_000))
  }

  @Test
  fun aWorkerInterruptedInItsTabAsksForAttentionOnceItStaysIdle() {
    for (before in listOf(State.WORKING, State.BLOCKED)) {
      val stopped = working.reported(status(before), order = 6, now = 4_000).reported(status(State.IDLE), order = 7, now = 5_000)
      assertNull(stopped.outcome(now = 5_000 + INTERRUPTED_SETTLE_MILLIS - 1))
      assertEquals(RunOutcome.Attention("interrupted:7"), stopped.outcome(now = 5_000 + INTERRUPTED_SETTLE_MILLIS), "$before")
    }
  }

  @Test
  fun anInterruptedWorkerThatSaysIdleAgainIsToldOnce() {
    val stopped = working.reported(status(State.IDLE), order = 6, now = 4_000)
    assertEquals(stopped, stopped.reported(status(State.IDLE), order = 7, now = 9_000))
  }

  @Test
  fun anInterruptedWorkerThatGoesOnIsWaitedFor() {
    val stopped = working.reported(status(State.IDLE), order = 6, now = 4_000)
    assertNull(stopped.reported(status(State.WORKING), order = 7, now = 5_000).outcome(now = 600_000))
    assertNull(stopped.sent(now = 5_000).outcome(now = 600_000))
  }

  @Test
  fun idleBeforeTheWorkIsNotAnInterruption() {
    val ready = started.foreground(isShell = false, now = 2_000).reported(status(State.IDLE), order = 5, now = 3_000)
    assertNull(ready.outcome(now = 600_000))
    val done = working.reported(status(State.DONE), order = 6, now = 4_000)
    assertNull(done.sent(now = 5_000).reported(status(State.IDLE), order = 7, now = 6_000).outcome(now = 600_000))
  }

  @Test
  fun aWorkerSentMoreWhileItWorksCanStillBeInterrupted() {
    val stopped = working.sent(now = 4_000).reported(status(State.IDLE), order = 6, now = 5_000)
    assertEquals(RunOutcome.Attention("interrupted:6"), stopped.outcome(now = 5_000 + INTERRUPTED_SETTLE_MILLIS))
  }

  @Test
  fun anInterruptedWorkerThatHadWrittenItsReportReturnsIt() {
    val stopped = working.reported(status(State.IDLE), order = 6, now = 5_000)
    assertEquals(RunOutcome.Result, stopped.outcome(now = 4_000 + RESULT_SETTLE_MILLIS, resultSince = 4_000))
  }

  @Test
  fun idleAfterTheEndKeepsTheEnd() {
    for (end in listOf(State.DONE, State.ERROR)) {
      val ended = working.reported(status(end), order = 6, now = 4_000)
      assertEquals(ended, ended.reported(status(State.IDLE), order = 7, now = 5_000))
    }
  }

  @Test
  fun anErrorKeepsWhatTheAgentSaidOfItAsOneLineUntilItGoesOn() {
    val said = status(State.ERROR).copy(message = "API error\n\u202Erate limit")
    val failed = working.reported(said, order = 6, now = 4_000)
    assertEquals("API error rate limit", failed.error)
    assertEquals(MAX_ERROR_LENGTH, working.reported(said.copy(message = "x".repeat(100_000)), order = 6, now = 4_000).error?.length)
    assertNull(working.reported(status(State.ERROR), order = 6, now = 4_000).error)
    assertNull(failed.reported(status(State.WORKING), order = 7, now = 5_000).error)
    assertNull(failed.sent(now = 5_000).error)
  }

  @Test
  fun theResultCountsOnceDoneIsReported() {
    val done = working.reported(status(State.DONE), order = 7, now = 5_000)
    assertEquals(RunOutcome.Result, done.outcome(now = 5_000, resultSince = 4_000))
  }

  @Test
  fun anErrorWithAResultStillReturnsTheResult() {
    val failed = working.reported(status(State.ERROR), order = 7, now = 5_000)
    assertEquals(RunOutcome.Result, failed.outcome(now = 5_000, resultSince = 4_000))
  }

  @Test
  fun aResultWithoutDoneCountsAfterTheSettleTime() {
    assertNull(working.outcome(now = 4_000 + RESULT_SETTLE_MILLIS - 1, resultSince = 4_000))
    assertEquals(RunOutcome.Result, working.outcome(now = 4_000 + RESULT_SETTLE_MILLIS, resultSince = 4_000))
  }

  @Test
  fun anAgentThatReportsNothingHasItsResultSoonerOnceTheFileIsStill() {
    val quiet = started.copy(reportsStatus = false).foreground(isShell = false, now = 2_000)
    assertNull(quiet.outcome(now = 4_000 + QUIET_RESULT_SETTLE_MILLIS - 1, resultSince = 4_000))
    assertEquals(RunOutcome.Result, quiet.outcome(now = 4_000 + QUIET_RESULT_SETTLE_MILLIS, resultSince = 4_000))
  }

  @Test
  fun doneWithoutAResultWaitsBrieflyForTheFile() {
    val done = working.reported(status(State.DONE), order = 7, now = 5_000)
    assertNull(done.outcome(now = 5_000 + DONE_WITHOUT_RESULT_MILLIS - 1))
    assertEquals(RunOutcome.NoResult, done.outcome(now = 5_000 + DONE_WITHOUT_RESULT_MILLIS))
  }

  @Test
  fun aSubagentsReportIsNotTheRunsOwn() {
    assertEquals(working, working.reported(status(State.DONE, id = "helper"), order = 7, now = 5_000))
    assertEquals(working, working.reported(status(State.DONE, id = "helper/search"), order = 8, now = 5_000))
  }

  @Test
  fun aProgramThatReportsOnlyUnderAnIdIsFollowedByTheFirstOne() {
    val named = started.reported(status(State.WORKING, id = "main"), order = 5, now = 3_000)
    assertEquals("main", named.record)
    assertEquals(State.DONE, named.reported(status(State.DONE, id = "main"), order = 6, now = 4_000).lastState)
    assertEquals(State.WORKING, named.reported(status(State.DONE, id = "other"), order = 7, now = 4_000).lastState)
  }

  @Test
  fun eachSendCountsAsANewInstruction() {
    assertEquals(1, working.instructions)
    assertEquals(2, working.sent(now = 9_000).instructions)
  }

  @Test
  fun endsWhenTheAgentLeavesAndTheShellIsBack() {
    val left = working.foreground(isShell = true, now = 6_000)
    assertEquals(RunOutcome.Ended, left.outcome(now = 6_000))
  }

  @Test
  fun endsWhenTheTerminalIsGone() {
    assertEquals(RunOutcome.Ended, working.outcome(now = 6_000, alive = false))
  }

  @Test
  fun sendForgetsTheReportsOfThePreviousInstruction() {
    val done = working.reported(status(State.DONE), order = 7, now = 5_000)
    val sent = done.sent(now = 9_000)
    assertEquals(RunPhase.WORKING, sent.phase)
    assertNull(sent.outcome(now = 9_000 + DONE_WITHOUT_RESULT_MILLIS + 1))
    val again = sent.reported(status(State.WORKING), order = 8, now = 9_500).reported(status(State.DONE), order = 9, now = 12_000)
    assertEquals(RunOutcome.Result, again.outcome(now = 12_000, resultSince = 11_000))
  }

  @Test
  fun attentionAlreadyAnsweredIsNotAnsweredAgain() {
    val attentions = Attentions()
    val blocked = RunOutcome.Attention("blocked:6")
    assertEquals(blocked, attentions.filter(RunId(1), blocked))
    assertNull(attentions.filter(RunId(1), blocked))
    assertEquals(RunOutcome.Attention("blocked:9"), attentions.filter(RunId(1), RunOutcome.Attention("blocked:9")))
    assertEquals(blocked, attentions.filter(RunId(2), blocked))
    assertEquals(RunOutcome.Result, attentions.filter(RunId(1), RunOutcome.Result))
  }

  @Test
  fun anOpenQuestionComesBeforeEveryOtherOutcome() {
    val blocked = working.reported(status(State.BLOCKED), order = 6, now = 4_000).asked("string or number?")
    assertEquals(RunOutcome.Question("question:1"), blocked.outcome(now = 4_000, resultSince = 3_000))
  }

  @Test
  fun askingTheSameQuestionAgainKeepsItsNumber() {
    val asked = working.asked("string or number?")
    assertEquals(asked, asked.asked("string or number?"))
    assertEquals(2, asked.asked("and the date format?").question?.number)
  }

  @Test
  fun anAnsweredQuestionIsNoLongerAnOutcome() {
    val answered = working.asked("string or number?").answered(1, "string")
    assertEquals("string", answered.question?.answer)
    assertNull(answered.outcome(now = 600_000))
  }

  @Test
  fun anAnswerIsGivenOnlyToAnOpenQuestion() {
    assertNull(working.answered(1, "string").question)
    assertNull(working.asked("string or number?").answered(2, "string").question?.answer)
    val answered = working.asked("string or number?").answered(1, "string")
    assertEquals(answered, answered.answered(1, "number"))
  }

  @Test
  fun askingAgainBeforeTakingTheAnswerKeepsTheAnswer() {
    val answered = working.asked("string or number?").answered(1, "string")
    assertEquals("string", answered.asked("string or number?").question?.answer)
  }

  @Test
  fun takingTheAnswerClosesTheQuestion() {
    assertNull(working.asked("string or number?").answered(1, "string").answerTaken().question)
  }

  @Test
  fun aNewQuestionAfterATakenAnswerGetsTheNextNumber() {
    val taken = working.asked("string or number?").answered(1, "string").answerTaken()
    assertEquals(2, taken.asked("string or number?").question?.number)
  }

  @Test
  fun sendDropsAQuestionTheWorkerStoppedFor() {
    assertNull(working.asked("string or number?").sent(now = 9_000).question)
  }

  @Test
  fun aRestoredRunReturnsItsReportBeforeTheStartRules() {
    val restored = started.copy(restored = true)
    assertEquals(RunOutcome.Result, restored.outcome(now = 1_000 + AGENT_START_LIMIT_MILLIS, resultSince = 1_000))
  }

  @Test
  fun aRestoredRunWithoutAReportAsksForASend() {
    val restored = started.copy(restored = true).foreground(isShell = false, now = 2_000)
    assertEquals(RunOutcome.NoResult, restored.outcome(now = 2_000 + SILENT_START_MILLIS))
  }

  @Test
  fun aRestoredRunWhoseTabClosedHasEnded() {
    assertEquals(RunOutcome.Ended, started.copy(restored = true).outcome(now = 1_000, alive = false))
  }

  @Test
  fun sendTakesARestoredRunBackToTheUsualRules() {
    val sent = started.copy(restored = true).foreground(isShell = false, now = 2_000).sent(now = 3_000)
    assertEquals(false, sent.restored)
    assertNull(sent.outcome(now = 3_000 + DONE_WITHOUT_RESULT_MILLIS + 1))
  }

  @Test
  fun aQuestionIsAnsweredOnceLikeAnAttention() {
    val attentions = Attentions()
    assertEquals(RunOutcome.Question("question:1"), attentions.filter(RunId(1), RunOutcome.Question("question:1")))
    assertNull(attentions.filter(RunId(1), RunOutcome.Question("question:1")))
  }

  @Test
  fun theElapsedTimeRunsFromTheInstructionUntilNow() {
    assertEquals(500L, started.elapsedMillis(now = 1_500))
    assertEquals(4_000L, working.elapsedMillis(now = 5_000))
    assertEquals(4_000L, working.reported(status(State.BLOCKED), order = 6, now = 4_000).elapsedMillis(now = 5_000))
  }

  @Test
  fun theElapsedTimeStopsAtTheDoneOrErrorReport() {
    assertEquals(3_000L, working.reported(status(State.DONE), order = 6, now = 4_000).elapsedMillis(now = 60_000))
    assertEquals(3_000L, working.reported(status(State.ERROR), order = 6, now = 4_000).elapsedMillis(now = 60_000))
    assertEquals(3_000L, working.reported(status(State.DONE), order = 6, now = 4_000).foreground(isShell = true, now = 5_000).elapsedMillis(now = 60_000))
  }

  @Test
  fun aSendStartsTheElapsedTimeAgain() {
    val sent = working.reported(status(State.DONE), order = 6, now = 4_000).sent(now = 9_000)
    assertEquals(1_000L, sent.elapsedMillis(now = 10_000))
  }

  @Test
  fun theElapsedTimeIsUnknownForARestoredRunAndAnAgentThatLeftWithoutAReport() {
    assertNull(started.copy(restored = true, timed = false).elapsedMillis(now = 5_000))
    assertNull(working.copy(timed = false).elapsedMillis(now = 5_000))
    assertNull(working.foreground(isShell = true, now = 4_000).elapsedMillis(now = 5_000))
    assertEquals(1_000L, started.copy(restored = true, timed = false).foreground(isShell = false, now = 2_000).sent(now = 3_000).elapsedMillis(now = 4_000))
  }

  @Test
  fun aSendReplacesTheTaskAndWhenItStarted() {
    val sent = working.copy(task = "Implement it.", startedAt = 100).sent(now = 9_000, wallNow = 900, task = "Address the review.")
    assertEquals("Address the review.", sent.task)
    assertEquals(900L, sent.startedAt)
  }

  @Test
  fun aTaskIsTheFirstLineWithSomethingToShow() {
    assertEquals("Implement issue #12.", taskSummary("\n  \n  Implement issue #12.  \nRun the tests."))
    assertNull(taskSummary(" \n\t\n"))
    assertNull(taskSummary(""))
  }

  @Test
  fun aTaskShowsNoHiddenOrControlCharactersAndIsCut() {
    assertEquals("Fix it now", taskSummary("Fix\u202E it\u0007now"))
    assertEquals(MAX_TASK_LENGTH, taskSummary("x".repeat(5_000))!!.length)
  }

  // Read on the store's thread for a send, whose text may be 960 KiB.
  @Test
  fun aTaskIsLookedForOnlyNearTheStartOfTheText() {
    assertNull(taskSummary("\n".repeat(5_000) + "Fix it."))
    assertEquals("Fix it.", taskSummary("\n".repeat(100) + "Fix it."))
  }
}
