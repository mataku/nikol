package io.github.mataku.nikol.delegation

import io.github.mataku.nikol.state.TerminalId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CallerTest {
  // nc 30 -> zsh 20 -> claude 10 -> fish 5 (the tab's shell) -> nikol 2 -> launchd 1
  private val parents = mapOf(30 to 20, 20 to 10, 10 to 5, 5 to 2, 2 to 1)
  private val shells = mapOf(5 to TerminalId(7), 99 to TerminalId(8))

  @Test
  fun walksUpToTheTabWhoseShellIsAnAncestor() {
    assertEquals(TerminalId(7), callerTerminal(30, parents::get, shells))
  }

  @Test
  fun theShellItselfIsInItsTab() {
    assertEquals(TerminalId(7), callerTerminal(5, parents::get, shells))
  }

  @Test
  fun aProcessOutsideEveryTabHasNone() {
    assertNull(callerTerminal(40, mapOf(40 to 2, 2 to 1)::get, shells))
  }

  @Test
  fun aChainThatBreaksOffHasNone() {
    assertNull(callerTerminal(30, mapOf(30 to 20)::get, shells))
  }

  @Test
  fun aLoopEnds() {
    assertNull(callerTerminal(30, mapOf(30 to 20, 20 to 30)::get, shells))
  }
}
