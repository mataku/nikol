package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.app.notice.FoundNotice
import io.github.mataku.nikol.settings.core.notice.NoticeKind
import io.github.mataku.nikol.settings.core.NoticeSetting
import io.github.mataku.nikol.settings.core.NoticeSettings
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TerminalNoticesTest {
  private val shown = TerminalId(1)
  private val behind = TerminalId(2)

  private fun state(worker: Boolean = false, focused: Boolean = true, settings: Settings = Settings(), agent: AgentRecords = AgentRecords()) = AppState(
    terminals = mapOf(shown to TerminalInfo(), behind to TerminalInfo(worker = worker, agent = agent)),
    workspaces = listOf(Workspace(WorkspaceId(1), listOf(Tab(TabId(1), shown), Tab(TabId(2), behind)), TabId(1), name = "api")),
    activeWorkspace = WorkspaceId(1),
    windowFocused = focused,
    settings = settings,
  )

  private val done = FoundNotice(NoticeKind.DONE, "a")
  private val error = FoundNotice(NoticeKind.ERROR, "b")

  @Test
  fun noticesAreNumberedFromTheNextIdAndNameTheirTabAndWorkspace() {
    val result = terminalNotices(state(), behind, listOf(done, error), firstId = 7)!!
    assertEquals(listOf(NoticeId(7), NoticeId(8)), result.notices.map { it.id })
    assertEquals(listOf(TabId(2), TabId(2)), result.notices.map { it.tab })
    assertEquals(listOf("api", "api"), result.notices.map { it.workspace })
  }

  @Test
  fun theMostUrgentKindSounds() {
    assertEquals(NoticeKind.ERROR, terminalNotices(state(), behind, listOf(done, error), 1)?.sound)
  }

  @Test
  fun aDoneInTheTerminalTheUserWatchesIsShownButQuiet() {
    val result = terminalNotices(state(), shown, listOf(done), 1)!!
    assertEquals(1, result.notices.size)
    assertNull(result.sound)
    assertEquals(NoticeKind.DONE, terminalNotices(state(focused = false), shown, listOf(done), 1)?.sound)
  }

  @Test
  fun aWorkersDoneIsQuiet() {
    assertNull(terminalNotices(state(worker = true), behind, listOf(done), 1)?.sound)
  }

  @Test
  fun nothingIsShownWhenTheSettingsTurnTheKindOffOrTheTerminalIsInNoWorkspace() {
    val off = Settings(notices = NoticeSettings(done = NoticeSetting(enabled = false)))
    assertNull(terminalNotices(state(settings = off), behind, listOf(done), 1))
    assertNull(terminalNotices(state(), TerminalId(3), listOf(done), 1))
  }

  @Test
  fun aBlockedNoticeKeepsWhatTheProgramWaitsForAndWhy() {
    val status = ProgramStatus(ProgramStatus.State.BLOCKED, ProgramStatus.Kind.PERMISSION, null, "", "claude-code", "", "approve Bash: rm -rf build\u202E")
    val result = terminalNotices(state(agent = AgentRecords().report(status, 1)), behind, listOf(FoundNotice(NoticeKind.BLOCKED, "")), 1)!!
    assertEquals(BlockedReason(ProgramStatus.Kind.PERMISSION, "approve Bash: rm -rf build"), result.notices.single().blocked)
  }

  @Test
  fun aNoticeOtherThanBlockedHasNoReason() {
    val status = ProgramStatus(ProgramStatus.State.DONE, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "Fixed the build")
    val result = terminalNotices(state(agent = AgentRecords().report(status, 1)), behind, listOf(FoundNotice(NoticeKind.DONE, "")), 1)!!
    assertNull(result.notices.single().blocked)
  }
}
