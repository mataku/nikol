package io.github.mataku.nikol.process

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerLookupTest {
  @Test
  fun aServerThatFailedToStartIsNotStartedAgainInTheSameLaunch() {
    var starts = 0
    val lookup = ServerLookup(find = { TerminalServerClient.Found.None }, start = { starts++; error("the terminal server did not answer") }, pause = {})
    assertNull(lookup.current())
    assertNull(lookup.current())
    assertEquals(1, starts)
  }

  @Test
  fun aServerThatFailedToStartLeavesNoProgramsKeptRatherThanUnreachable() {
    val lookup = ServerLookup(find = { TerminalServerClient.Found.None }, start = { error("the terminal server did not answer") }, pause = {})
    lookup.current()
    assertFalse(lookup.unavailable)
  }

  @Test
  fun aBusyServerIsAskedAgainForAWhileAndThenLeft() {
    var finds = 0
    var starts = 0
    val lookup = ServerLookup(find = { finds++; TerminalServerClient.Found.Busy }, start = { starts++; error("not expected") }, pause = {})
    assertNull(lookup.current())
    assertNull(lookup.current())
    assertEquals(11, finds)
    assertEquals(0, starts)
    assertTrue(lookup.unavailable)
  }
}
