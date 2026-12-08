package io.github.mataku.nikol.terminal.protocol

private const val HEADER = 4

// Far above any message: an Open carries the environment, which is a few kilobytes.
private const val MAX_FRAME = 1 shl 20

private const val OPEN: Byte = 1
private const val RESIZE: Byte = 2
private const val CLOSE: Byte = 3
private const val FOREGROUND_QUERY: Byte = 4
private const val COLORS: Byte = 5
private const val HELLO: Byte = 6
private const val ATTACH: Byte = 7
private const val KEEP: Byte = 8
private const val SHUTDOWN: Byte = 9
private const val DISCARD: Byte = 10
private const val RECEIVED: Byte = 11
private const val OPENED: Byte = 64
private const val EXITED: Byte = 65
private const val FOREGROUND_ANSWER: Byte = 66
private const val WELCOME: Byte = 67
private const val ATTACHED: Byte = 68

object ControlCodec {
  // The messages that open, keep and leave a connection, apart so that each function stays short.
  private fun encodeSession(message: ControlMessage, out: Output) {
    when (message) {
        is ControlMessage.Hello -> {
          out.byte(HELLO)
          out.int(message.protocol)
          out.string(message.vtVersion)
        }

        is ControlMessage.Keep -> {
          out.byte(KEEP)
          out.byte(if (message.keep) 1 else 0)
        }

        ControlMessage.Shutdown -> out.byte(SHUTDOWN)

        is ControlMessage.Discard -> {
          out.byte(DISCARD)
          out.string(message.live)
        }

        is ControlMessage.Welcome -> {
          out.byte(WELCOME)
          out.int(message.protocol)
          out.string(message.vtVersion)
          out.int(message.running.size)
          message.running.forEach {
            out.string(it.live)
            out.int(it.pid)
          }
          out.int(message.ended.size)
          message.ended.forEach {
            out.string(it.live)
            out.int(it.code)
          }
        }

      else -> error("not a session message: $message")
    }
  }

  fun encode(message: ControlMessage): ByteArray {
    val out = Output()
    when (message) {
      is ControlMessage.Open -> {
        out.byte(OPEN)
        out.int(message.id)
        out.size(message.size)
        out.strings(message.argv)
        out.strings(message.environment)
        out.optional(message.directory)
        out.optional(message.fallbackDirectory)
        out.colors(message.colors)
      }

      is ControlMessage.Resize -> {
        out.byte(RESIZE)
        out.int(message.id)
        out.size(message.size)
      }

      is ControlMessage.Close -> {
        out.byte(CLOSE)
        out.int(message.id)
      }

      is ControlMessage.Received -> {
        out.byte(RECEIVED)
        out.int(message.id)
      }

      is ControlMessage.ForegroundQuery -> {
        out.byte(FOREGROUND_QUERY)
        out.int(message.request)
        out.int(message.id)
      }

      is ControlMessage.Colors -> {
        out.byte(COLORS)
        out.int(message.id)
        out.colors(message.colors)
      }

      is ControlMessage.Attach -> {
        out.byte(ATTACH)
        out.int(message.id)
        out.string(message.live)
        out.size(message.size)
        out.colors(message.colors)
      }

      is ControlMessage.Hello, is ControlMessage.Keep, ControlMessage.Shutdown, is ControlMessage.Discard, is ControlMessage.Welcome -> encodeSession(message, out)

      is ControlMessage.Opened -> {
        out.byte(OPENED)
        out.int(message.id)
        out.int(message.pid)
        out.string(message.live)
      }

      is ControlMessage.Attached -> {
        out.byte(ATTACHED)
        out.int(message.id)
        out.int(message.pid)
        out.int(message.snapshotBytes)
        out.int(message.eventBytes)
      }

      is ControlMessage.Exited -> {
        out.byte(EXITED)
        out.int(message.id)
        out.int(message.code)
      }

      is ControlMessage.ForegroundAnswer -> {
        out.byte(FOREGROUND_ANSWER)
        out.int(message.request)
        out.int(message.group)
        out.optional(message.name)
        out.byte(if (message.isShell) 1 else 0)
      }
    }
    return out.frame()
  }

  internal fun decode(payload: ByteArray): ControlMessage {
    val input = Input(payload)
    val message = when (val type = input.byte()) {
      OPEN -> ControlMessage.Open(input.int(), input.size(), input.strings(), input.strings(), input.optional(), input.optional(), input.colors())
      RESIZE -> ControlMessage.Resize(input.int(), input.size())
      CLOSE -> ControlMessage.Close(input.int())
      RECEIVED -> ControlMessage.Received(input.int())
      FOREGROUND_QUERY -> ControlMessage.ForegroundQuery(input.int(), input.int())
      COLORS -> ControlMessage.Colors(input.int(), input.colors())
      HELLO -> ControlMessage.Hello(input.int(), input.string())
      ATTACH -> ControlMessage.Attach(input.int(), input.string(), input.size(), input.colors())
      KEEP -> ControlMessage.Keep(input.byte() == 1.toByte())
      SHUTDOWN -> ControlMessage.Shutdown
      DISCARD -> ControlMessage.Discard(input.string())
      WELCOME -> welcome(input) ?: return ControlMessage.Welcome(input.peekedProtocol, input.peekedVersion, emptyList(), emptyList())
      OPENED -> ControlMessage.Opened(input.int(), input.int(), input.string())
      ATTACHED -> ControlMessage.Attached(input.int(), input.int(), input.int(), input.int())
      EXITED -> ControlMessage.Exited(input.int(), input.int())
      FOREGROUND_ANSWER -> ControlMessage.ForegroundAnswer(input.int(), input.int(), input.optional(), input.byte() == 1.toByte())
      else -> throw ProtocolException("unknown message type $type")
    }
    if (!input.atEnd) throw ProtocolException("bytes left after a message")
    return message
  }
}

private fun welcome(input: Input): ControlMessage.Welcome? {
  val protocol = input.int()
  val version = input.string()
  if (protocol != PROTOCOL_VERSION) {
    input.peekedProtocol = protocol
    input.peekedVersion = version
    return null
  }
  val running = List(input.count()) { RunningTerminal(input.string(), input.int()) }
  val ended = List(input.count()) { EndedTerminal(input.string(), input.int()) }
  return ControlMessage.Welcome(protocol, version, running, ended)
}

class FrameDecoder {
  private var buffer = ByteArray(0)
  private var filled = 0

  fun push(bytes: ByteArray, length: Int): List<ControlMessage> {
    if (filled + length > buffer.size) buffer = buffer.copyOf(maxOf(filled + length, buffer.size * 2))
    bytes.copyInto(buffer, filled, 0, length)
    filled += length
    val messages = ArrayList<ControlMessage>()
    var start = 0
    while (filled - start >= HEADER) {
      val size = readInt(buffer, start)
      if (size !in 1..MAX_FRAME) throw ProtocolException("frame of $size bytes")
      if (filled - start - HEADER < size) break
      messages += ControlCodec.decode(buffer.copyOfRange(start + HEADER, start + HEADER + size))
      start += HEADER + size
    }
    buffer.copyInto(buffer, 0, start, filled)
    filled -= start
    return messages
  }
}

private fun readInt(bytes: ByteArray, at: Int): Int =
  ((bytes[at].toInt() and 0xFF) shl 24) or ((bytes[at + 1].toInt() and 0xFF) shl 16) or ((bytes[at + 2].toInt() and 0xFF) shl 8) or (bytes[at + 3].toInt() and 0xFF)

private class Output {
  private var bytes = ByteArray(64)
  private var length = HEADER

  fun byte(value: Byte) {
    ensure(1)
    bytes[length++] = value
  }

  fun int(value: Int) {
    ensure(4)
    bytes[length++] = (value ushr 24).toByte()
    bytes[length++] = (value ushr 16).toByte()
    bytes[length++] = (value ushr 8).toByte()
    bytes[length++] = value.toByte()
  }

  fun size(size: WindowSize) {
    int(size.cols)
    int(size.rows)
    int(size.cellWidth)
    int(size.cellHeight)
  }

  fun colors(colors: TerminalColors) {
    int(colors.foreground)
    int(colors.background)
    int(colors.cursor)
    colors.palette.forEach(::int)
  }

  fun string(value: String) {
    val encoded = value.encodeToByteArray()
    int(encoded.size)
    ensure(encoded.size)
    encoded.copyInto(bytes, length)
    length += encoded.size
  }

  fun optional(value: String?) {
    byte(if (value == null) 0 else 1)
    if (value != null) string(value)
  }

  fun strings(values: List<String>) {
    int(values.size)
    values.forEach(::string)
  }

  fun frame(): ByteArray {
    val size = length - HEADER
    if (size > MAX_FRAME) throw ProtocolException("message of $size bytes")
    bytes[0] = (size ushr 24).toByte()
    bytes[1] = (size ushr 16).toByte()
    bytes[2] = (size ushr 8).toByte()
    bytes[3] = size.toByte()
    return bytes.copyOf(length)
  }

  private fun ensure(more: Int) {
    if (length + more > bytes.size) bytes = bytes.copyOf(maxOf(length + more, bytes.size * 2))
  }
}

private class Input(private val bytes: ByteArray) {
  private var at = 0

  val atEnd: Boolean get() = at == bytes.size
  var peekedProtocol = 0
  var peekedVersion = ""

  fun count(): Int = int().also { if (it !in 0..bytes.size) throw ProtocolException("bad count $it") }

  fun byte(): Byte {
    need(1)
    return bytes[at++]
  }

  fun int(): Int {
    need(4)
    return readInt(bytes, at).also { at += 4 }
  }

  fun size() = WindowSize(int(), int(), int(), int()).bounded()

  fun colors() = TerminalColors(int(), int(), int(), IntArray(TerminalColors.PALETTE_SIZE) { int() })

  fun string(): String {
    val size = int()
    if (size < 0) throw ProtocolException("negative length")
    need(size)
    return bytes.decodeToString(at, at + size).also { at += size }
  }

  fun optional(): String? = when (byte()) {
    0.toByte() -> null
    1.toByte() -> string()
    else -> throw ProtocolException("bad optional marker")
  }

  fun strings(): List<String> {
    val count = int()
    if (count !in 0..bytes.size) throw ProtocolException("bad count $count")
    return List(count) { string() }
  }

  private fun need(count: Int) {
    if (count > bytes.size - at) throw ProtocolException("message ends early")
  }
}
