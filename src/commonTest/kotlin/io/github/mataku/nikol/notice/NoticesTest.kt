package io.github.mataku.nikol.notice

import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.terminal.ProgramStatus.State
import kotlin.test.Test
import kotlin.test.assertEquals

class NoticesTest {
  private var order = 0L

  private fun AgentRecords.with(state: State, id: String = "") =
    report(ProgramStatus(state, ProgramStatus.Kind.NONE, null, id, "claude-code", "", ""), order++)

  private fun kinds(before: AgentRecords, after: AgentRecords) = noticesBetween(before, after).map { it.kind to it.id }

  @Test
  fun aRecordThatTurnsDoneErrorOrBlockedGivesANotice() {
    val working = AgentRecords().with(State.WORKING)
    assertEquals(listOf(NoticeKind.DONE to ""), kinds(working, working.with(State.DONE)))
    assertEquals(listOf(NoticeKind.ERROR to ""), kinds(working, working.with(State.ERROR)))
    assertEquals(listOf(NoticeKind.BLOCKED to ""), kinds(working, working.with(State.BLOCKED)))
  }

  @Test
  fun aRecordThatAppearsAlreadyDoneGivesANotice() {
    assertEquals(listOf(NoticeKind.DONE to ""), kinds(AgentRecords(), AgentRecords().with(State.DONE)))
  }

  @Test
  fun theSameStateReportedTwiceGivesOneNotice() {
    val done = AgentRecords().with(State.WORKING).with(State.DONE)
    assertEquals(emptyList(), kinds(done, done.with(State.DONE)))
  }

  @Test
  fun blockedAgainAfterWorkingGivesASecondNotice() {
    val working = AgentRecords().with(State.BLOCKED).with(State.WORKING)
    assertEquals(listOf(NoticeKind.BLOCKED to ""), kinds(working, working.with(State.BLOCKED)))
  }

  @Test
  fun workingIdleAndClearGiveNoNotice() {
    val done = AgentRecords().with(State.DONE)
    assertEquals(emptyList(), kinds(done, done.with(State.WORKING)))
    assertEquals(emptyList(), kinds(done, done.with(State.IDLE)))
    assertEquals(emptyList(), kinds(done, done.with(State.CLEAR)))
  }

  @Test
  fun aSubagentGivesNoNotice() {
    val parent = AgentRecords().with(State.WORKING, "main")
    val child = parent.with(State.WORKING, "main/explore")
    assertEquals(emptyList(), kinds(child, child.with(State.DONE, "main/explore")))
  }

  @Test
  fun recordsBelowTheRootGiveNoNoticeWhileTheRootIsShownAlone() {
    val root = AgentRecords().with(State.WORKING).with(State.WORKING, "tool")
    assertEquals(emptyList(), kinds(root, root.with(State.DONE, "tool")))
  }

  @Test
  fun topLevelRecordsWithoutARootEachGiveANotice() {
    val two = AgentRecords().with(State.WORKING, "a").with(State.WORKING, "b")
    assertEquals(listOf(NoticeKind.ERROR to "b"), kinds(two, two.with(State.ERROR, "b")))
  }

  @Test
  fun theMostUrgentKindIsBlockedThenErrorThenDone() {
    assertEquals(NoticeKind.BLOCKED, listOf(NoticeKind.DONE, NoticeKind.BLOCKED, NoticeKind.ERROR).min())
    assertEquals(NoticeKind.ERROR, listOf(NoticeKind.DONE, NoticeKind.ERROR).min())
  }

  @Test
  fun theMostUrgentKindGivesTheSound() {
    val found = listOf(FoundNotice(NoticeKind.DONE, "a"), FoundNotice(NoticeKind.BLOCKED, "b"), FoundNotice(NoticeKind.ERROR, "c"))
    assertEquals(NoticeKind.BLOCKED, soundKindOf(found, watched = false))
  }

  @Test
  fun doneOnATerminalTheUserIsWatchingGivesNoSound() {
    assertEquals(null, soundKindOf(listOf(FoundNotice(NoticeKind.DONE, "")), watched = true))
    assertEquals(NoticeKind.DONE, soundKindOf(listOf(FoundNotice(NoticeKind.DONE, "")), watched = false))
  }

  @Test
  fun errorAndBlockedOnATerminalTheUserIsWatchingStillGiveTheirSound() {
    assertEquals(NoticeKind.ERROR, soundKindOf(listOf(FoundNotice(NoticeKind.DONE, "a"), FoundNotice(NoticeKind.ERROR, "b")), watched = true))
    assertEquals(NoticeKind.BLOCKED, soundKindOf(listOf(FoundNotice(NoticeKind.BLOCKED, "")), watched = true))
  }
}
