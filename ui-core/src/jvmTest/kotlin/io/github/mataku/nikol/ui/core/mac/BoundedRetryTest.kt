package io.github.mataku.nikol.ui.core.mac

import kotlin.test.Test
import kotlin.test.assertEquals

class BoundedRetryTest {
  private val pending = ArrayList<() -> Unit>()
  private var attempts = 0
  private lateinit var retry: BoundedRetry

  private fun failing() = BoundedRetry(3, { pending += it }) { attempts++ }.also { retry = it }

  @Test
  fun attemptsThatNeverSucceedStopAtTheLimit() {
    failing().start()
    do retry.finished(false) while (pending.removeFirstOrNull()?.invoke() != null)
    assertEquals(3, attempts)
  }

  @Test
  fun startingAgainWhileAChainRunsStartsNoSecondChain() {
    failing().start()
    retry.start()
    retry.start()
    assertEquals(1, attempts)
  }

  @Test
  fun aSuccessEndsTheChainAndAStartAfterItTriesAgain() {
    failing().start()
    retry.finished(true)
    assertEquals(emptyList(), pending)
    retry.start()
    assertEquals(2, attempts)
  }

  @Test
  fun aStartWhileAChainRunsTriesOnceMoreWhenTheChainEnds() {
    failing().start()
    retry.start()
    retry.finished(true)
    assertEquals(2, attempts)
  }

  @Test
  fun startsDuringAChainDoNotResetItsCountButBeginTheNextChain() {
    failing().start()
    do {
      retry.start()
      retry.finished(false)
    } while (pending.removeFirstOrNull()?.invoke() != null)
    assertEquals(4, attempts)
  }

  @Test
  fun anAttemptThatThrowsEndsItsChainSoALaterStartRuns() {
    var calls = 0
    retry = BoundedRetry(3, { pending += it }) { if (calls++ == 0) error("no main queue") }
    retry.start()
    retry.start()
    assertEquals(2, calls)
  }
}
