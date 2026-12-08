package io.github.mataku.nikol.terminal.server

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ServerLogTest {
  @Test
  fun aLineTakesItsRoomUntilTheLogIsFull() {
    assertEquals(100, reserved(written = 0, size = 100, most = 1000))
    assertEquals(1000, reserved(written = 900, size = 100, most = 1000))
    assertNull(reserved(written = 950, size = 100, most = 1000))
  }

  // Lines refused once the log is full are not counted, so that the count stays at the limit however long a failure repeats rather than wrapping past Int's range.
  @Test
  fun aFullLogStaysFullForEveryLineAfter() {
    assertNull(reserved(written = 1000, size = 1, most = 1000))
    assertNull(reserved(written = Int.MAX_VALUE, size = Int.MAX_VALUE, most = Int.MAX_VALUE))
  }

  @Test
  fun aLineCannotBreakIntoTwo() {
    assertEquals("""cannot start /bin/sh in /tmp/x\nnikol-terminal-server: forged\x1b[31m""", oneLogLine("cannot start /bin/sh in /tmp/x\nnikol-terminal-server: forged\u001b[31m"))
    assertEquals("""a\rb\tc\x7f""", oneLogLine("a\rb\tc\u007f"))
    assertEquals("plain é line", oneLogLine("plain é line"))
  }
}
