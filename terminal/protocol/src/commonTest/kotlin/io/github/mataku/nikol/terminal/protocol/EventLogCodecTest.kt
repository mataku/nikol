package io.github.mataku.nikol.terminal.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class EventLogCodecTest {
  @Test
  fun aLogSurvivesARoundTrip() {
    val log = EventLog(
      listOf(
        RecordedEvent.Foreground(5_000, "claude", isShell = false),
        RecordedEvent.Status(4_000, state = 1, kind = 0, progress = -1, id = "", app = "claude-code", title = "作業中", message = "editing"),
        RecordedEvent.Detached(3_000),
        RecordedEvent.Prompt(100),
        RecordedEvent.Foreground(50, "zsh", isShell = true),
      ),
      cut = true,
    )
    assertEquals(log, EventLogCodec.decode(EventLogCodec.encode(log)))
  }

  @Test
  fun aTruncatedLogIsRefused() {
    val bytes = EventLogCodec.encode(EventLog(listOf(RecordedEvent.Prompt(1)), cut = false))
    assertFailsWith<ProtocolException> { EventLogCodec.decode(bytes.copyOf(bytes.size - 1)) }
  }
}
