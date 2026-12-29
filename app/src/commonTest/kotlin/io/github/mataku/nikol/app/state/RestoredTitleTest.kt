package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RestoredTitleTest {
  private val claude = AgentRecords().report(ProgramStatus(ProgramStatus.State.IDLE, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""), 0)
  private val restored = TerminalInfo(agent = claude, foregroundIsShell = false, restoredTitle = RestoredTitle("Fix the login bug", "claude-code"))

  private fun TerminalInfo.titled(title: String) = copy(title = title).followingRestoredTitle(this)

  @Test
  fun theRestoredTitleStaysWhileTheAgentHasNotNamedItself() {
    val after = restored.titled("✳ ")
    assertEquals(RestoredTitle("Fix the login bug", "claude-code"), after.restoredTitle)
  }

  @Test
  fun theFirstNameAfterARestoreIsRememberedButNotShown() {
    val after = restored.titled("✳ Claude Code")
    assertEquals("Fix the login bug", after.agentRows().single().name)
    assertEquals("Claude Code", after.restoredTitle?.firstName)
  }

  @Test
  fun aSpinnerTurningOnTheFirstNameKeepsTheRestoredTitle() {
    val after = restored.titled("✳ Claude Code").titled("⠂ Claude Code").titled("⠐ Claude Code")
    assertEquals("Fix the login bug", after.agentRows().single().name)
  }

  @Test
  fun aNewNameFromTheAgentReplacesTheRestoredTitle() {
    val after = restored.titled("✳ Claude Code").titled("⠂ Add a scrollbar")
    assertNull(after.restoredTitle)
    assertEquals("Add a scrollbar", after.agentRows().single().name)
  }

  @Test
  fun theShellComingBackDropsTheRestoredTitle() {
    val after = restored.copy(foregroundIsShell = true).followingRestoredTitle(restored)
    assertNull(after.restoredTitle)
  }

  @Test
  fun theShellBeforeTheAgentStartsKeepsTheRestoredTitle() {
    val beforeStart = restored.copy(foregroundIsShell = true)
    assertEquals("Fix the login bug", beforeStart.copy(process = "fish").followingRestoredTitle(beforeStart).restoredTitle?.title)
  }

  @Test
  fun anotherAgentInTheTabDropsTheRestoredTitle() {
    val failedResume = restored.copy(agent = AgentRecords(), foregroundIsShell = true)
    val codex = AgentRecords().report(ProgramStatus(ProgramStatus.State.IDLE, ProgramStatus.Kind.NONE, null, "", "codex", "", ""), 0)
    val after = failedResume.copy(agent = codex).followingRestoredTitle(failedResume)
    assertNull(after.restoredTitle)
    assertEquals("Codex", after.agentRows().single().name)
  }

  @Test
  fun aTerminalWithoutARestoredTitleIsLeftAsItIs() {
    val plain = TerminalInfo(agent = claude, foregroundIsShell = false)
    val after = plain.titled("✳ Topic")
    assertEquals(plain.copy(title = "✳ Topic"), after)
  }
}
