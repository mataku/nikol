package io.github.mataku.nikol.lens.protocol

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LensFramesTest {
  @Test
  fun aFrameReadsBackAsItWasWritten() {
    val bytes = encodeFrame(FrameKind.DISPATCH, 7, dispatchBody(500, """{"state":{}}"""))
    val header = decodeFrameHeader(bytes, readByApp = false)
    assertEquals(FrameKind.DISPATCH, header.kind)
    assertEquals(7, header.lens)
    val body = bytes.copyOfRange(FRAME_HEADER_BYTES, bytes.size)
    assertEquals(header.length, body.size)
    assertEquals(500L to """{"state":{}}""", decodeDispatch(body))
  }

  @Test
  fun aBodyOverTheLimitIsRefused() {
    val bytes = encodeFrame(FrameKind.OK, 1, ByteArray(0))
    bytes[0] = 0x7f
    assertFailsWith<FrameException> { decodeFrameHeader(bytes, readByApp = true) }
    bytes[0] = 0xff.toByte()
    assertFailsWith<FrameException> { decodeFrameHeader(bytes, readByApp = true) }
  }

  @Test
  fun anUnknownKindIsRefused() {
    val bytes = encodeFrame(FrameKind.OK, 1, ByteArray(0))
    bytes[4] = 99
    assertFailsWith<FrameException> { decodeFrameHeader(bytes, readByApp = true) }
  }

  @Test
  fun aKindFromTheWrongSideIsRefused() {
    assertFailsWith<FrameException> { decodeFrameHeader(encodeFrame(FrameKind.DISPATCH, 1, ByteArray(0)), readByApp = true) }
    assertFailsWith<FrameException> { decodeFrameHeader(encodeFrame(FrameKind.OK, 1, ByteArray(0)), readByApp = false) }
  }

  @Test
  fun aBodyOverTheLimitIsNotWritten() {
    assertFailsWith<IllegalArgumentException> { encodeFrame(FrameKind.LOAD, 1, ByteArray(MAX_FRAME_BODY_BYTES + 1)) }
  }

  @Test
  fun messagesReadBack() {
    val open = OpenLens(loadMillis = 2_000, memoryBytes = 64L shl 20, replyChars = 1_000, outputChars = 100, home = "/Users/me", place = "side")
    assertEquals(open, decodeMessage<OpenLens>(encodeMessage(open)))
    val call = HostCall("readTextFile", listOf("/x", null))
    assertEquals(call, decodeMessage<HostCall>(encodeMessage(call)))
    assertEquals(Answer(JsonNull), decodeMessage<Answer>(encodeMessage(Answer(JsonNull))))
    assertEquals(Answer(JsonPrimitive(true)), decodeMessage<Answer>(encodeMessage(Answer(JsonPrimitive(true)))))
    assertEquals(Hello(LENS_SERVER_PROTOCOL_VERSION), decodeMessage<Hello>(encodeMessage(Hello(LENS_SERVER_PROTOCOL_VERSION))))
  }

  @Test
  fun aMalformedMessageIsAFrameException() {
    assertFailsWith<FrameException> { decodeMessage<HostCall>("{".encodeToByteArray()) }
    assertFailsWith<FrameException> { decodeMessage<HostCall>("""{"name":1}""".encodeToByteArray()) }
    assertFailsWith<FrameException> { decodeDispatch(ByteArray(3)) }
  }

  @Test
  fun aLongReadsBack() {
    for (value in listOf(0L, 1L, 500L, Long.MAX_VALUE, -1L)) assertContentEquals(longBytes(value), longBytes(longAt(longBytes(value), 0)))
  }
}
