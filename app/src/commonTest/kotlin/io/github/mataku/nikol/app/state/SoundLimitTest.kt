package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.settings.core.notice.NoticeKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SoundLimitTest {
  private val limit = SoundLimit()
  private val terminal = TerminalId(1)

  @Test
  fun soundsWithoutAPausePlayOnceInEachGap() {
    val played = (0L..5_000L step 100).filter { limit.plays(terminal, NoticeKind.BLOCKED, it) }
    assertEquals(listOf(0L, 2_000L, 4_000L), played)
  }

  @Test
  fun anotherKindAndAnotherTerminalAreNotHeldBack() {
    assertTrue(limit.plays(terminal, NoticeKind.ERROR, 0))
    assertTrue(limit.plays(terminal, NoticeKind.BLOCKED, 1))
    assertTrue(limit.plays(TerminalId(2), NoticeKind.ERROR, 1))
    assertFalse(limit.plays(terminal, NoticeKind.ERROR, 1))
  }

  @Test
  fun aTerminalThatIsForgottenStartsAnew() {
    limit.plays(terminal, NoticeKind.DONE, 0)
    limit.forget(terminal)
    assertTrue(limit.plays(terminal, NoticeKind.DONE, 1))
  }
}
