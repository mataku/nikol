package io.github.mataku.nikol.terminal.runtime

import io.github.mataku.nikol.terminal.protocol.STATUS_STATE_CLEAR
import kotlin.test.Test
import kotlin.test.assertEquals

class ProgramStatusNumbersTest {
  // The app turns libghostty-vt's numbers into states by position, and the terminal server checks a clear by its number.
  @Test
  fun theStatesKeepLibghosttyVtsNumbering() {
    assertEquals(listOf("IDLE", "WORKING", "DONE", "BLOCKED", "ERROR", "CLEAR"), ProgramStatus.State.entries.map { it.name })
    assertEquals(STATUS_STATE_CLEAR, ProgramStatus.State.CLEAR.ordinal)
  }
}
