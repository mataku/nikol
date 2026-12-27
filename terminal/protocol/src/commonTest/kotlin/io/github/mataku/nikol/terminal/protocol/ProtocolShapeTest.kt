package io.github.mataku.nikol.terminal.protocol

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Holds what the app and the terminal server say to each other to the version they compare: the server outlives the app, so an app that was updated
 * meets the server of the one before it, and has to learn from the version that the two do not match.
 */
class ProtocolShapeTest {
  private val size = WindowSize(122, 40, 9, 18)
  private val colors = TerminalColors(1, 2, 3, IntArray(TerminalColors.PALETTE_SIZE) { it })

  private val messages = listOf(
    ControlMessage.Open(7, size, listOf("a", "b"), listOf("C=d"), "/e", null, colors),
    ControlMessage.Resize(7, size),
    ControlMessage.Close(7),
    ControlMessage.Received(7),
    ControlMessage.ForegroundQuery(3, 7),
    ControlMessage.Colors(7, colors),
    ControlMessage.Hello(5, "1.0"),
    ControlMessage.Attach(7, "aa", size, colors),
    ControlMessage.Keep(true),
    ControlMessage.Shutdown,
    ControlMessage.Discard("aa"),
    ControlMessage.Welcome(5, "1.0", listOf(RunningTerminal("aa", 8)), listOf(EndedTerminal("bb", 9))),
    ControlMessage.Opened(7, 8, "aa"),
    ControlMessage.Attached(7, 8, 9, 10),
    ControlMessage.Exited(7, 9),
    ControlMessage.ForegroundAnswer(3, 8, "vim", isShell = true),
  )

  private val events = listOf(
    RecordedEvent.Status(1, 2, 3, 4, "a", "b", "c", "d"),
    RecordedEvent.Prompt(1),
    RecordedEvent.Foreground(1, "vim", isShell = true),
    RecordedEvent.Detached(1),
  )

  @Test
  fun everyMessageAndEventIsInTheShape() {
    assertEquals(16, messages.map(::nameOf).toSet().size)
    assertEquals(4, events.map(::nameOf).toSet().size)
  }

  @Test
  fun aMessageThatChangedShapeRaisesTheVersion() {
    val shape = (messages.map { "${nameOf(it)} ${digest(ControlCodec.encode(it))}" } + events.map { "${nameOf(it)} ${digest(EventLogCodec.encode(EventLog(listOf(it), cut = true)))}" })
      .joinToString("\n")
    assertEquals(
      SHAPES[PROTOCOL_VERSION],
      shape,
      "What the app and the terminal server say changed shape: raise PROTOCOL_VERSION and add the new shape to SHAPES under it, leaving the ones there as they are.",
    )
  }

  // Read across versions, so raising the version does not allow these to change.
  @Test
  fun whatEveryVersionReadsKeepsItsShape() {
    assertEquals("0000000c060000000500000003312e30", hex(ControlCodec.encode(ControlMessage.Hello(5, "1.0"))))
    // After the length, since a later version may add to a Welcome.
    assertEquals("430000000500000003312e30", hex(ControlCodec.encode(ControlMessage.Welcome(5, "1.0", emptyList(), emptyList()))).drop(8).take(24))
    assertEquals("000000020801", hex(ControlCodec.encode(ControlMessage.Keep(true))))
    assertEquals("0000000109", hex(ControlCodec.encode(ControlMessage.Shutdown)))
  }

  // Without an else, so that a new message does not compile until it is named here; add it to messages or events too, and to the count below.
  private fun nameOf(message: ControlMessage): String = when (message) {
    is ControlMessage.Open -> "Open"
    is ControlMessage.Resize -> "Resize"
    is ControlMessage.Close -> "Close"
    is ControlMessage.Received -> "Received"
    is ControlMessage.ForegroundQuery -> "ForegroundQuery"
    is ControlMessage.Colors -> "Colors"
    is ControlMessage.Hello -> "Hello"
    is ControlMessage.Attach -> "Attach"
    is ControlMessage.Keep -> "Keep"
    ControlMessage.Shutdown -> "Shutdown"
    is ControlMessage.Discard -> "Discard"
    is ControlMessage.Welcome -> "Welcome"
    is ControlMessage.Opened -> "Opened"
    is ControlMessage.Attached -> "Attached"
    is ControlMessage.Exited -> "Exited"
    is ControlMessage.ForegroundAnswer -> "ForegroundAnswer"
  }

  private fun nameOf(event: RecordedEvent): String = when (event) {
    is RecordedEvent.Status -> "event Status"
    is RecordedEvent.Prompt -> "event Prompt"
    is RecordedEvent.Foreground -> "event Foreground"
    is RecordedEvent.Detached -> "event Detached"
  }

  // The length and a hash (FNV-1a), since a palette alone is a kilobyte.
  private fun digest(bytes: ByteArray): String =
    "${bytes.size} ${bytes.fold(0x811c9dc5u) { hash, byte -> (hash xor (byte.toUInt() and 0xFFu)) * 16777619u }.toString(16)}"

  private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

  private companion object {
    val SHAPES = mapOf(
      2 to """
        Open 1094 e92b28b8
        Resize 25 bcbe82ae
        Close 9 91905da6
        Received 9 c6ca9bbe
        ForegroundQuery 13 81414ffe
        Colors 1045 fc956974
        Hello 16 e6f554c8
        Attach 1067 5f682043
        Keep 6 d0964c2c
        Shutdown 5 f50e63d1
        Discard 11 2943a7be
        Welcome 44 d4d63354
        Opened 19 14b435e1
        Attached 21 55003cee
        Exited 13 f8e5d31f
        ForegroundAnswer 22 1fa7e7cf
        event Status 46 f688996
        event Prompt 14 71bb9b34
        event Foreground 22 e882814d
        event Detached 14 2f2a194e
      """.trimIndent(),
    )
  }
}
