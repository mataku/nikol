package io.github.mataku.nikol.persist

import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.terminal.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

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
}
