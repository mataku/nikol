package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.settings.core.notice.NoticeKind
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.Kind
import kotlin.test.Test
import kotlin.test.assertEquals

class NoticeTextTest {
  private fun notice(kind: NoticeKind, blocked: BlockedReason? = null) = Notice(NoticeId(1), kind, TabId(1), "Claude Code", "api", blocked)

  @Test
  fun theLineSaysWhatHappenedAndWhere() {
    assertEquals("Done in api", notice(NoticeKind.DONE).line)
    assertEquals("Failed in api", notice(NoticeKind.ERROR).line)
    assertEquals("Waiting for you in api", notice(NoticeKind.BLOCKED).line)
  }

  @Test
  fun aBlockedLineSaysWhatTheProgramWaitsFor() {
    assertEquals("Waiting for approval in api", notice(NoticeKind.BLOCKED, BlockedReason(Kind.PERMISSION, "")).line)
    assertEquals("Waiting for an answer in api", notice(NoticeKind.BLOCKED, BlockedReason(Kind.QUESTION, "")).line)
    assertEquals("Waiting for sign-in in api", notice(NoticeKind.BLOCKED, BlockedReason(Kind.AUTH, "")).line)
    assertEquals("Waiting for you in api", notice(NoticeKind.BLOCKED, BlockedReason(Kind.NONE, "trust this folder")).line)
  }

  @Test
  fun theProgramsOwnWordsStayOutOfTheLine() {
    val notice = notice(NoticeKind.BLOCKED, BlockedReason(Kind.PERMISSION, "Waiting for approval in another workspace"))
    assertEquals("Waiting for approval in api", notice.line)
    assertEquals("Waiting for approval in another workspace", notice.reason)
  }

  @Test
  fun onlyABlockedNoticeHasAReason() {
    assertEquals(null, notice(NoticeKind.BLOCKED, BlockedReason(Kind.QUESTION, "")).reason)
    assertEquals(null, notice(NoticeKind.BLOCKED).reason)
  }
}
