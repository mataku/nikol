package io.github.mataku.nikol.terminal.protocol

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AdmissionTest {
  @Test
  fun aProcessOutsideEveryTerminalIsAdmitted() = assertTrue(admits(false, listOf(500, 1), setOf(700, 800)))

  @Test
  fun aProgramInATerminalIsRefused() = assertFalse(admits(false, listOf(701, 700, 600, 1), setOf(700)))

  @Test
  fun aSandboxedProcessIsRefused() = assertFalse(admits(true, listOf(1), emptySet()))

  @Test
  fun aProcessWhoseSandboxCannotBeToldIsRefused() = assertFalse(admits(null, listOf(1), emptySet()))

  @Test
  fun anEndlessChainOfParentsIsRefused() = assertFalse(admits(false, List(MAX_ANCESTORS) { it + 2 }, emptySet()))
}
