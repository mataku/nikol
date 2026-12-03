package io.github.mataku.nikol.mod.app

import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.persist.AgentApp
import io.github.mataku.nikol.persist.AgentSession
import io.github.mataku.nikol.persist.AgentSessions
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.terminal.Foreground
import io.github.mataku.nikol.terminal.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ModSessionsTest {
  private var lookups = 0
  private var sessionId = "7a9412ae-d34d-4fa9-9053-1dcc88c96070"
  private val sessions = AgentSessions { app, group ->
    lookups++
    if (app == AgentApp.CLAUDE_CODE && group == 42) AgentSession("/Users/me/nikol", sessionId) else null
  }
  private var probes = 0
  private var foreground: Foreground? = Foreground(42, "2.1.332", isShell = false)
  private val modSessions = ModSessions({
    probes++
    foreground
  }, sessions)

  private fun report(state: ProgramStatus.State, records: AgentRecords = AgentRecords(), order: Long = 1) =
    records.report(ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""), order)

  private val working = TerminalInfo(agent = report(ProgramStatus.State.WORKING), foregroundIsShell = false)

  @Test
  fun findsTheSessionOfTheAgentInTheForeground() {
    assertEquals(sessionId, modSessions.sessionOf(TerminalId(1), working))
  }

  @Test
  fun aShellInTheForegroundHasNoSession() {
    foreground = Foreground(42, "fish", isShell = true)
    assertNull(modSessions.sessionOf(TerminalId(1), working))
  }

  // States change with every turn of Claude Code's title spinner, and each lookup reads files.
  @Test
  fun looksUpAgainOnlyWhenTheAgentRecordsChange() {
    repeat(5) { modSessions.sessionOf(TerminalId(1), working) }
    assertEquals(1, lookups)

    sessionId = "01a21855-399d-7ae2-ba97-7d4f8abc1a93"
    val done = working.copy(agent = report(ProgramStatus.State.DONE, working.agent, order = 2))
    assertEquals(sessionId, modSessions.sessionOf(TerminalId(1), done))
    assertEquals(2, lookups)
  }

  @Test
  fun asksForTheForegroundOnlyWhenTheTerminalChanges() {
    repeat(5) { modSessions.sessionOf(TerminalId(1), working.copy(title = "spinner $it")) }
    assertEquals(1, probes)
  }

  @Test
  fun aNewForegroundProcessIsLookedUpAgain() {
    modSessions.sessionOf(TerminalId(1), working.copy(process = "2.1.332"))
    foreground = Foreground(43, "2.1.333", isShell = false)
    assertNull(modSessions.sessionOf(TerminalId(1), working.copy(process = "2.1.333")))
    assertEquals(2, lookups)
  }

  @Test
  fun aClosedTerminalIsLookedUpAfreshIfItsIdComesBack() {
    modSessions.sessionOf(TerminalId(1), working)
    modSessions.retain(emptySet())
    modSessions.sessionOf(TerminalId(1), working)
    assertEquals(2, lookups)
  }
}
