package io.github.mataku.nikol.persist

import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.terminal.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class LayoutInputsTest {
  private val id = TerminalId(1)

  private fun state(info: TerminalInfo) = AppState(terminals = mapOf(id to info))

  private fun reported(state: ProgramStatus.State) = AgentRecords().report(ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""), 0)

  @Test
  fun aNewTitleNeedsNoSave() {
    assertEquals(layoutInputs(state(TerminalInfo(title = "a"))), layoutInputs(state(TerminalInfo(title = "b"))))
  }

  @Test
  fun aNewDirectoryOrProgramNeedsASave() {
    assertNotEquals(layoutInputs(state(TerminalInfo(directory = "/a"))), layoutInputs(state(TerminalInfo(directory = "/b"))))
    assertNotEquals(layoutInputs(state(TerminalInfo(process = "fish"))), layoutInputs(state(TerminalInfo(process = "claude"))))
  }

  @Test
  fun anAgentsNewStateNeedsASave() {
    val working = TerminalInfo(agent = reported(ProgramStatus.State.WORKING))
    val idle = TerminalInfo(agent = reported(ProgramStatus.State.IDLE))
    assertNotEquals(layoutInputs(state(working)), layoutInputs(state(idle)))
  }

  @Test
  fun aChangeOfOnlyATitleIsNoLayoutChange() {
    val before = state(TerminalInfo(title = "⠋ claude", directory = "/a"))
    val after = before.copy(terminals = before.terminals.mapValues { (_, info) -> info.copy(title = "⠙ claude") })
    assertFalse(layoutChanged(before, after))
  }

  @Test
  fun aChangeOfADirectoryAnAgentOrATerminalIsALayoutChange() {
    val before = state(TerminalInfo(directory = "/a", agent = reported(ProgramStatus.State.WORKING)))
    assertTrue(layoutChanged(before, before.copy(terminals = before.terminals.mapValues { (_, info) -> info.copy(directory = "/b") })))
    assertTrue(layoutChanged(before, before.copy(terminals = before.terminals.mapValues { (_, info) -> info.copy(agent = reported(ProgramStatus.State.IDLE)) })))
    assertTrue(layoutChanged(before, before.copy(terminals = before.terminals + (TerminalId(2) to TerminalInfo(directory = "/c")))))
  }

  @Test
  fun anAgentsNewMessageIsNoLayoutChange() {
    val before = state(TerminalInfo(agent = reported(ProgramStatus.State.WORKING)))
    val after = before.copy(terminals = before.terminals.mapValues { (_, info) -> info.copy(agent = AgentRecords(info.agent.records.mapValues { (_, r) -> r.copy(message = "reading") })) })
    assertFalse(layoutChanged(before, after))
  }
}
