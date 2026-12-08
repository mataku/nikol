package io.github.mataku.nikol.terminal.protocol

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StatusReportsTest {
  @Test
  fun aReportIsTakenOnlyWhileAProgramOtherThanTheShellIsInFront() {
    assertTrue(takesStatus(clears = false, shellInFront = false))
    assertFalse(takesStatus(clears = false, shellInFront = true))
  }

  @Test
  fun aClearIsTakenFromAnyone() {
    assertTrue(takesStatus(clears = true, shellInFront = true))
    assertTrue(takesStatus(clears = true, shellInFront = false))
  }
}
