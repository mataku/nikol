package io.github.mataku.nikol.delegation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WaitChoiceTest {
  private fun entry(id: Int, outcome: RunOutcome?, returned: Boolean = false) = WaitEntry(RunId(id), outcome, returned)

  @Test
  fun keepsWaitingWhileNoRunHasAnOutcome() {
    assertNull(chooseOutcome(listOf(entry(1, null), entry(2, null))))
  }

  @Test
  fun returnsTheFirstRunWithAnOutcomeInTheOrderGiven() {
    assertEquals(entry(3, RunOutcome.NoResult), chooseOutcome(listOf(entry(2, null), entry(3, RunOutcome.NoResult), entry(1, RunOutcome.Result))))
  }

  @Test
  fun skipsARunWhoseOutcomeWasAlreadyReturned() {
    assertEquals(entry(2, RunOutcome.Result), chooseOutcome(listOf(entry(1, RunOutcome.Result, returned = true), entry(2, RunOutcome.Result))))
  }

  @Test
  fun keepsWaitingForTheOthersOnceAReturnedRunIsSkipped() {
    assertNull(chooseOutcome(listOf(entry(1, RunOutcome.Result, returned = true), entry(2, null))))
  }

  @Test
  fun returnsTheFirstAgainWhenEveryRunWasReturned() {
    val first = entry(1, RunOutcome.Ended, returned = true)
    assertEquals(first, chooseOutcome(listOf(first, entry(2, RunOutcome.Result, returned = true))))
  }

  @Test
  fun aSingleRunReturnsItsOutcomeEveryTime() {
    val done = entry(1, RunOutcome.Result, returned = true)
    assertEquals(done, chooseOutcome(listOf(done)))
  }

  @Test
  fun onlyFinalOutcomesAreRemembered() {
    assertEquals(listOf(true, true, true, false, false), listOf(RunOutcome.Result, RunOutcome.NoResult, RunOutcome.Ended, RunOutcome.Attention("blocked:1"), RunOutcome.Question("question:1")).map { it.final })
  }

  @Test
  fun aReturnedOutcomeCountsOnlyForTheInstructionItAnswered() {
    val returned = ReturnedOutcomes()
    returned.mark(RunId(1), instructions = 1)
    assertEquals(true, returned.has(RunId(1), instructions = 1))
    assertEquals(false, returned.has(RunId(1), instructions = 2))
    assertEquals(false, returned.has(RunId(2), instructions = 1))
  }
}
