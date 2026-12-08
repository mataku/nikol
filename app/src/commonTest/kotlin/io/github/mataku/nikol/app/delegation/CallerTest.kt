package io.github.mataku.nikol.app.delegation

import io.github.mataku.nikol.app.state.TerminalId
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

  @Test
  fun aShellIsRememberedWithItsStartTime() {
    assertEquals(SeenShell(5, 100), seenShell(null, 5, mapOf(5 to 100L)::get))
    assertEquals(SeenShell(5, 100), seenShell(SeenShell(5, 100), 5, mapOf(5 to 999L)::get))
    assertEquals(SeenShell(6, 200), seenShell(SeenShell(5, 100), 6, mapOf(6 to 200L)::get))
    assertNull(seenShell(null, 5, emptyMap<Int, Long>()::get))
  }

  @Test
  fun aShellIdGivenToAnotherProcessMatchesNoTab() {
    val shell = SeenShell(5, 100)
    assertEquals(5, liveShellId(shell, mapOf(5 to 100L)::get))
    assertNull(liveShellId(shell, mapOf(5 to 250L)::get))
    assertNull(liveShellId(shell, emptyMap<Int, Long>()::get))
    assertNull(liveShellId(null, mapOf(5 to 100L)::get))
  }
}
