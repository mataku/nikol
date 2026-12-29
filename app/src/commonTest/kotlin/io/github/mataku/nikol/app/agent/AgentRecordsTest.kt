package io.github.mataku.nikol.app.agent

import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.Kind
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AgentRecordsTest {
  private var order = 0L

  private fun status(
    state: State,
    id: String = "",
    app: String = "",
    title: String = "",
    message: String = "",
    kind: Kind = Kind.NONE,
    progress: Int? = null,
  ) = ProgramStatus(state, kind, progress, id, app, title, message)

  private fun AgentRecords.report(vararg statuses: ProgramStatus): AgentRecords =
    statuses.fold(this) { records, status -> records.report(status, order++) }

  @Test
  fun aReportOfTheSameStateKeepsTheTimeTheStateBegan() {
    val records = AgentRecords()
      .report(status(State.DONE, app = "claude-code"), 0, at = 1_000)
      .report(status(State.DONE, app = "claude-code", message = "again"), 1, at = 9_000)
    assertEquals(1_000, records.agents.single().stateSince)
  }

  @Test
  fun aRowCarriesTheTimeItsStateBegan() {
    val records = AgentRecords()
      .report(status(State.WORKING, app = "claude-code"), 0, at = 1_000)
      .report(status(State.DONE, app = "claude-code", title = "fix"), 1, at = 5_000)
      .report(status(State.WORKING, id = "fix/helper"), 2, at = 7_000)
    val row = records.agents.single()
    assertEquals(5_000, row.stateSince)
  }

  @Test
  fun aReportReplacesTheWholeRecord() {
    val records = AgentRecords().report(
      status(State.BLOCKED, app = "claude-code", message = "approve Write: a.kt", kind = Kind.PERMISSION),
      status(State.WORKING, app = "claude-code"),
    )
    val row = records.agents.single()
    assertEquals(AgentMark.WORKING, row.mark)
    assertEquals("", row.message)
  }

  @Test
  fun aProgramIsRunningUntilItEnds() {
    assertFalse(AgentRecords().isRunning)
    val records = AgentRecords().report(status(State.DONE, app = "claude-code"))
    assertTrue(records.isRunning)
    assertFalse(records.programEnded().isRunning)
  }

  @Test
  fun clearRemovesTheRecordAndEverythingBeneathIt() {
    val records = AgentRecords().report(
      status(State.WORKING, app = "build"),
      status(State.WORKING, id = "build", title = "build"),
      status(State.WORKING, id = "build/test", title = "test"),
      status(State.WORKING, id = "lint", title = "lint"),
      status(State.CLEAR, id = "build"),
    )
    assertEquals(setOf("", "lint"), records.records.keys)
  }

  @Test
  fun clearWithAnEmptyIdRemovesEverything() {
    val records = AgentRecords().report(
      status(State.WORKING, app = "claude-code"),
      status(State.WORKING, id = "sub"),
      status(State.CLEAR),
    )
    assertTrue(records.isEmpty)
  }

  @Test
  fun clearDoesNotTouchRecordsThatOnlyShareAPrefix() {
    val records = AgentRecords().report(
      status(State.WORKING, id = "build"),
      status(State.WORKING, id = "builder"),
      status(State.CLEAR, id = "build"),
    )
    assertEquals(setOf("builder"), records.records.keys)
  }

  @Test
  fun anEndedProgramKeepsOnlyUnreadDoneAndError() {
    val records = AgentRecords().report(
      status(State.WORKING, id = "a"),
      status(State.BLOCKED, id = "b"),
      status(State.IDLE, id = "c"),
      status(State.DONE, id = "d"),
      status(State.ERROR, id = "e"),
    ).seen().report(status(State.DONE, id = "f"), status(State.ERROR, id = "g")).programEnded()
    assertEquals(setOf("f", "g"), records.records.keys)
  }

  @Test
  fun recordsWithNothingToEndStayTheSameValue() {
    val empty = AgentRecords()
    assertSame(empty, empty.programEnded())
    val ended = AgentRecords().report(status(State.DONE, app = "claude-code")).programEnded()
    assertSame(ended, ended.programEnded())
  }

  @Test
  fun anUnreadDoneLeftByAnEndedProgramGoesOnceSeen() {
    val records = AgentRecords().report(status(State.DONE, app = "claude-code")).programEnded()
    assertEquals(AgentMark.IDLE_UNREAD, records.agents.single().mark)
    assertTrue(records.seen().isEmpty)
  }

  @Test
  fun theOldestRecordGoesWhenTheLimitIsPassed() {
    var records = AgentRecords()
    repeat(AgentRecords.LIMIT) { records = records.report(status(State.WORKING, id = "r$it")) }
    records = records.report(status(State.WORKING, id = "r0"))
    records = records.report(status(State.WORKING, id = "new"))
    assertEquals(AgentRecords.LIMIT, records.records.size)
    assertTrue("r0" in records.records && "r1" !in records.records && "new" in records.records)
  }

  @Test
  fun doneIsAnUnreadIdleUntilSeen() {
    val records = AgentRecords().report(status(State.DONE, app = "claude-code"))
    assertEquals(AgentMark.IDLE_UNREAD, records.agents.single().mark)
    assertTrue(records.hasUnread)
    val seen = records.seen()
    assertEquals(AgentMark.IDLE, seen.agents.single().mark)
    assertTrue(!seen.hasUnread)
  }

  @Test
  fun anErrorIsUnreadUntilSeen() {
    val records = AgentRecords().report(status(State.ERROR, app = "claude-code"))
    assertEquals(AgentMark.ERROR_UNREAD, records.agents.single().mark)
    assertEquals(AgentMark.IDLE, records.seen().agents.single().mark)
  }

  @Test
  fun aNewDoneIsUnreadAgainAfterAnEarlierOneWasSeen() {
    val records = AgentRecords().report(status(State.DONE)).seen().report(status(State.WORKING), status(State.DONE))
    assertEquals(AgentMark.IDLE_UNREAD, records.agents.single().mark)
  }

  @Test
  fun seenReturnsTheSameRecordsWhenNothingIsUnread() {
    val records = AgentRecords().report(status(State.WORKING))
    assertTrue(records.seen() === records)
  }

  @Test
  fun subagentsHangBelowTheirNearestAncestor() {
    val records = AgentRecords().report(
      status(State.WORKING, app = "claude-code"),
      status(State.WORKING, id = "explore"),
      status(State.WORKING, id = "explore/grep"),
      status(State.WORKING, id = "plan/draft"),
    )
    val root = records.agents.single()
    assertEquals("Claude Code", root.name)
    assertEquals(listOf("explore", "draft"), root.children.map { it.name })
    assertEquals(listOf("grep"), root.children.first().children.map { it.name })
  }

  @Test
  fun withoutARootEveryTopRecordIsAnAgent() {
    val records = AgentRecords().report(
      status(State.WORKING, id = "us-east", app = "deploy"),
      status(State.WORKING, id = "eu-west", app = "deploy"),
    )
    assertEquals(listOf("us-east", "eu-west"), records.agents.map { it.name })
  }

  @Test
  fun aRecordTakesItsAppFromTheNearestAncestor() {
    val records = AgentRecords().report(
      status(State.WORKING, app = "codex"),
      status(State.WORKING, id = "a", title = "Helper"),
    )
    val child = records.agents.single().children.single()
    assertEquals("codex", child.app)
    assertEquals("Helper", child.name)
  }

  @Test
  fun namesComeFromTheTitleThenTheApp() {
    assertEquals("Claude Code", AgentRecords().report(status(State.IDLE, app = "claude-code")).agents.single().name)
    assertEquals("Codex", AgentRecords().report(status(State.IDLE, app = "codex")).agents.single().name)
    assertEquals("cargo", AgentRecords().report(status(State.IDLE, app = "cargo")).agents.single().name)
    assertEquals("Deploy", AgentRecords().report(status(State.IDLE, app = "x", title = "Deploy")).agents.single().name)
  }

  @Test
  fun theTerminalTitleNamesTheSessionWhenTheReportHasNoTitle() {
    val records = AgentRecords().report(status(State.WORKING, app = "claude-code"))
    assertEquals("Fix the login bug", records.agents("Fix the login bug").single().name)
    assertEquals("Claude Code", records.agents("").single().name)
  }

  @Test
  fun aLeadingStatusGlyphIsLeftOutOfTheTerminalTitle() {
    val records = AgentRecords().report(status(State.WORKING, app = "claude-code"))
    assertEquals("Fix the login bug", records.agents("✳ Fix the login bug").single().name)
    assertEquals("Refactor", records.agents("⠂ Refactor").single().name)
    assertEquals("日本語のタイトル", records.agents("日本語のタイトル").single().name)
    assertEquals("Claude Code", records.agents("✳ ").single().name)
  }

  @Test
  fun theDirectoryAfterABarIsLeftOutOfTheTerminalTitle() {
    val records = AgentRecords().report(status(State.DONE, app = "codex"))
    assertEquals("Create hello.txt with hi", records.agents("Create hello.txt with hi | codex-run", "codex-run").single().name)
    assertEquals("a | b", records.agents("a | b", "codex-run").single().name)
  }

  @Test
  fun aTerminalTitleThatIsOnlyTheDirectoryNamesNothing() {
    val records = AgentRecords().report(status(State.WORKING, app = "codex"))
    assertEquals("Codex", records.agents("⠋ codex-run", "codex-run").single().name)
  }

  @Test
  fun aReportedTitleWinsOverTheTerminalTitle() {
    val records = AgentRecords().report(status(State.WORKING, app = "claude-code", title = "Reported"))
    assertEquals("Reported", records.agents("From the terminal").single().name)
  }

  @Test
  fun aRestoredTitleNamesTheSessionInPlaceOfTheTerminalTitle() {
    val records = AgentRecords().report(status(State.IDLE, app = "claude-code"))
    assertEquals("Fix the login bug", records.agents("✳ Claude Code", restoredTitle = "Fix the login bug").single().name)
  }

  @Test
  fun aReportedTitleWinsOverARestoredTitle() {
    val records = AgentRecords().report(status(State.IDLE, app = "claude-code", title = "Reported"))
    assertEquals("Reported", records.agents("", restoredTitle = "Fix the login bug").single().name)
  }

  @Test
  fun theOwnNameIsTheReportedTitleOrTheTopicAndNeverAFallback() {
    val untitled = AgentRecords().report(status(State.IDLE, app = "claude-code"))
    assertEquals("Fix the login bug", untitled.ownName("✳ Fix the login bug"))
    assertEquals("", untitled.ownName("✳ "))
    assertEquals("", AgentRecords().report(status(State.DONE, app = "codex")).ownName("⠋ codex-run", "codex-run"))
    assertEquals("Reported", AgentRecords().report(status(State.IDLE, app = "claude-code", title = "Reported")).ownName("Topic"))
    assertEquals("", AgentRecords().report(status(State.WORKING, id = "us-east", app = "deploy")).ownName("Topic"))
  }

  @Test
  fun theTerminalTitleOnlyNamesTheRoot() {
    val withRoot = AgentRecords().report(status(State.WORKING, app = "claude-code"), status(State.WORKING, id = "explore"))
    assertEquals("explore", withRoot.agents("Topic").single().children.single().name)
    val withoutRoot = AgentRecords().report(status(State.WORKING, id = "us-east", app = "deploy"))
    assertEquals("us-east", withoutRoot.agents("Topic").single().name)
  }

  @Test
  fun invisibleFormattingIsRemovedFromTheTerminalTitle() {
    val records = AgentRecords().report(status(State.WORKING, app = "claude-code"))
    assertEquals("ab", records.agents("a\u202Eb").single().name)
  }

  @Test
  fun rowsGoInOrderOfUrgencyThenOfCreation() {
    val records = AgentRecords().report(
      status(State.WORKING, app = "claude-code"),
      status(State.IDLE, id = "a"),
      status(State.WORKING, id = "b"),
      status(State.DONE, id = "c"),
      status(State.BLOCKED, id = "d"),
      status(State.ERROR, id = "e"),
      status(State.WORKING, id = "f"),
    )
    assertEquals(listOf("d", "e", "c", "b", "f", "a"), records.agents.single().children.map { it.name })
  }

  @Test
  fun aReportDoesNotMoveARecordAheadOfItsEqualsCreatedEarlier() {
    val records = AgentRecords().report(
      status(State.WORKING, id = "a"),
      status(State.WORKING, id = "b"),
      status(State.WORKING, id = "a", message = "still"),
    )
    assertEquals(listOf("a", "b"), records.agents.map { it.name })
  }

  @Test
  fun anAgentIsAsUrgentAsItsMostUrgentSubagent() {
    val records = AgentRecords().report(
      status(State.IDLE, id = "quiet"),
      status(State.IDLE, id = "busy"),
      status(State.BLOCKED, id = "busy/ask"),
    )
    assertEquals(listOf("busy", "quiet"), records.agents.map { it.name })
    assertEquals(AgentMark.BLOCKED, records.agents.first().urgency)
  }

  @Test
  fun aRowIsWorkingWhenItOrASubagentIs() {
    val records = AgentRecords().report(status(State.IDLE, app = "claude-code"), status(State.WORKING, id = "explore"))
    assertTrue(records.agents.single().isWorking)
    assertTrue(!AgentRecords().report(status(State.IDLE)).agents.single().isWorking)
  }

  @Test
  fun blockedRowsCarryTheirMessage() {
    val records = AgentRecords().report(status(State.BLOCKED, app = "claude-code", message = "approve Write: a.kt", kind = Kind.PERMISSION))
    val row = records.agents.single()
    assertEquals(AgentMark.BLOCKED, row.mark)
    assertEquals("approve Write: a.kt", row.message)
  }

  @Test
  fun invisibleFormattingIsRemovedFromProgramText() {
    val records = AgentRecords().report(status(State.BLOCKED, title = "a‮b​c﻿", message = "x⁦y⁩"))
    val row = records.agents.single()
    assertEquals("abc", row.name)
    assertEquals("xy", row.message)
  }

  @Test
  fun aNameTakenFromTheIdOrTheAppLosesItsInvisibleCharacters() {
    val records = AgentRecords().report(
      status(State.WORKING, app = "claude-code"),
      status(State.WORKING, id = "jobs/build\u202Etxt.exe"),
    )
    assertEquals(listOf("buildtxt.exe"), records.agents.single().children.map { it.name })
    assertEquals("evil", AgentRecords().report(status(State.WORKING, app = "ev\u200Bil")).agents.single().name)
    assertEquals("Codex", AgentRecords().report(status(State.WORKING, id = "\u200B", app = "codex")).agents.single().name)
  }
}
