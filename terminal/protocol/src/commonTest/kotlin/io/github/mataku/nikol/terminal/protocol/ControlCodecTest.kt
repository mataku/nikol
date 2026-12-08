package io.github.mataku.nikol.terminal.protocol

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
      ControlMessage.Received(7),
      ControlMessage.ForegroundQuery(request = 3, id = 7),
      ControlMessage.Colors(7, colors),
      ControlMessage.Opened(7, pid = 4321, live = "0123456789abcdef0123456789abcdef"),
      ControlMessage.Hello(PROTOCOL_VERSION, "1.0.3"),
      ControlMessage.Welcome(
        PROTOCOL_VERSION,
        "1.0.3",
        running = listOf(RunningTerminal("aa", 100), RunningTerminal("bb", 200)),
        ended = listOf(EndedTerminal("cc", 0)),
      ),
      ControlMessage.Attach(8, "aa", WindowSize(80, 24, 8, 16), colors),
      ControlMessage.Attached(8, pid = 100, snapshotBytes = 123_456, eventBytes = 789),
      ControlMessage.Discard("0123456789abcdef0123456789abcdef"),
      ControlMessage.Keep(true),
      ControlMessage.Shutdown,
      ControlMessage.Exited(7, code = 130),
      ControlMessage.ForegroundAnswer(request = 3, group = 4400, name = "vim", isShell = false),
      ControlMessage.ForegroundAnswer(request = 4, group = 0, name = null, isShell = false),
    )
    for (message in messages) assertEquals(message, roundTrip(message))
  }

  // Any later version must still read these: an app updated while an older server runs has to learn that the two do not match.
  @Test
  fun aWelcomeFromAnotherVersionKeepsOnlyItsVersions() {
    val future = ControlCodec.encode(ControlMessage.Welcome(PROTOCOL_VERSION + 1, "9.9.9", listOf(RunningTerminal("aa", 1)), emptyList()))
    val tail = byteArrayOf(1, 2, 3)
    val frame = future.copyOf(future.size + tail.size).also { tail.copyInto(it, future.size) }
    val size = frame.size - 4
    frame[0] = (size ushr 24).toByte()
    frame[1] = (size ushr 16).toByte()
    frame[2] = (size ushr 8).toByte()
    frame[3] = size.toByte()
    assertEquals(ControlMessage.Welcome(PROTOCOL_VERSION + 1, "9.9.9", emptyList(), emptyList()), FrameDecoder().push(frame, frame.size).single())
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

  @Test
  fun aSizeOutOfRangeIsBoundedWhereItIsDecoded() {
    val resize = roundTrip(ControlMessage.Resize(1, WindowSize(0, 100_000, -5, Int.MAX_VALUE))) as ControlMessage.Resize
    assertEquals(WindowSize(1, WindowSize.MAX_CELLS, 0, WindowSize.MAX_CELL_PIXELS), resize.size)
    val open = roundTrip(ControlMessage.Open(1, WindowSize(-1, 0, 0, 0), listOf("/bin/sh"), emptyList(), null, null, colors)) as ControlMessage.Open
    assertEquals(WindowSize(1, 1, 0, 0), open.size)
  }
}
