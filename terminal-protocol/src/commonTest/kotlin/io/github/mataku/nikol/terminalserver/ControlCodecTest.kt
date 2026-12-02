package io.github.mataku.nikol.terminalserver

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ControlCodecTest {
  private fun roundTrip(message: ControlMessage): ControlMessage {
    val frame = ControlCodec.encode(message)
    val decoder = FrameDecoder()
    val decoded = decoder.push(frame, frame.size)
    assertEquals(1, decoded.size)
    return decoded.single()
  }

  private val colors = TerminalColors(0xECEEF0, 0x283137, 0xEDEEED, IntArray(256) { it * 3 })

  @Test
  fun everyMessageSurvivesARoundTrip() {
    val messages = listOf(
      ControlMessage.Open(
        id = 7,
        size = WindowSize(122, 40, 9, 18),
        argv = listOf("/bin/zsh", "-l"),
        environment = listOf("TERM=xterm-256color", "LANG=ja_JP.UTF-8"),
        directory = "/Users/me/src/日本語",
        fallbackDirectory = null,
        colors = colors,
      ),
      ControlMessage.Resize(7, WindowSize(80, 24, 8, 16)),
      ControlMessage.Close(7),
      ControlMessage.ForegroundQuery(request = 3, id = 7),
      ControlMessage.Colors(7, colors),
      ControlMessage.Opened(7, pid = 4321),
      ControlMessage.Exited(7, code = 130),
      ControlMessage.ForegroundAnswer(request = 3, group = 4400, name = "vim", isShell = false),
      ControlMessage.ForegroundAnswer(request = 4, group = 0, name = null, isShell = false),
    )
    for (message in messages) assertEquals(message, roundTrip(message))
  }

  @Test
  fun framesSplitAndJoinedAnywhereDecodeTheSame() {
    val a = ControlCodec.encode(ControlMessage.Close(1))
    val b = ControlCodec.encode(ControlMessage.Exited(2, 0))
    val joined = a + b
    for (cut in 0..joined.size) {
      val decoder = FrameDecoder()
      val first = decoder.push(joined.copyOfRange(0, cut), cut)
      val rest = joined.copyOfRange(cut, joined.size)
      val second = decoder.push(rest, rest.size)
      assertEquals(listOf(ControlMessage.Close(1), ControlMessage.Exited(2, 0)), first + second)
    }
  }

  @Test
  fun aFrameLongerThanTheLimitIsRefused() {
    val header = byteArrayOf(0x7F, 0, 0, 0)
    assertFailsWith<ProtocolException> { FrameDecoder().push(header, header.size) }
  }

  @Test
  fun anUnknownTypeIsRefused() {
    val frame = byteArrayOf(0, 0, 0, 1, 0x70)
    assertFailsWith<ProtocolException> { FrameDecoder().push(frame, frame.size) }
  }

  @Test
  fun aTruncatedPayloadIsRefused() {
    val frame = ControlCodec.encode(ControlMessage.Exited(2, 0))
    frame[3] = (frame[3] - 2).toByte()
    assertFailsWith<ProtocolException> { FrameDecoder().push(frame, frame.size) }
  }

  @Test
  fun aMissingDirectoryStaysMissing() {
    val open = ControlMessage.Open(1, WindowSize(80, 24, 1, 1), listOf("/bin/sh"), emptyList(), null, null, colors)
    val back = roundTrip(open) as ControlMessage.Open
    assertNull(back.directory)
    assertNull(back.fallbackDirectory)
  }
}
