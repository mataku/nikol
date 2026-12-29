package io.github.mataku.nikol.app.persist

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class LayoutInputsTest {
  private val id = TerminalId(1)

  private fun state(info: TerminalInfo) = AppState(terminals = mapOf(id to info))

  private fun reported(state: ProgramStatus.State) = AgentRecords().report(ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""), 0)

  @Test
  fun aNewDirectoryOrProgramNeedsASave() {
    assertNotEquals(layoutInputs(state(TerminalInfo(directory = "/a"))), layoutInputs(state(TerminalInfo(directory = "/b"))))
    assertNotEquals(layoutInputs(state(TerminalInfo(process = "fish"))), layoutInputs(state(TerminalInfo(process = "claude"))))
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

  @Test
  fun theSidebarsSectionsTradingPlacesIsALayoutChange() {
    val before = state(TerminalInfo())
    assertTrue(layoutChanged(before, before.copy(projectsBelow = true)))
  }

  // Compared terminal by terminal: a report in one tab is the common change, and it must not cost a look at every other tab.
  @Test
  fun oneTerminalsChangeIsFoundAmongOthersThatStayed() {
    val other = TerminalId(2)
    val before = AppState(terminals = mapOf(id to TerminalInfo(directory = "/a"), other to TerminalInfo(directory = "/b", agent = reported(ProgramStatus.State.WORKING))))
    fun with(change: (TerminalInfo) -> TerminalInfo) = before.copy(terminals = before.terminals + (other to change(before.terminals.getValue(other))))
    assertFalse(layoutChanged(before, with { it.copy(agent = AgentRecords(it.agent.records.mapValues { (_, r) -> r.copy(message = "reading") })) }))
    assertTrue(layoutChanged(before, with { it.copy(agent = reported(ProgramStatus.State.DONE)) }))
    assertTrue(layoutChanged(before, before.copy(terminals = mapOf(id to before.terminals.getValue(id), TerminalId(3) to before.terminals.getValue(other)))))
  }
}
