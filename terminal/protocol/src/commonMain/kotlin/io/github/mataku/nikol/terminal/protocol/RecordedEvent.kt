package io.github.mataku.nikol.terminal.protocol

/** What the server saw in a terminal that the app's rules act on, with how long ago it happened, so that an app that comes back can apply it in order. */
sealed interface RecordedEvent {
  val ageMillis: Long

  /** An OSC 7501 report, with its state and kind as libghostty-vt numbers them. Taken only while a program other than the shell was in the foreground, or a clear. */
  data class Status(
    override val ageMillis: Long,
    val state: Int,
    val kind: Int,
    val progress: Int,
    val id: String,
    val app: String,
    val title: String,
    val message: String,
  ) : RecordedEvent

  data class Prompt(override val ageMillis: Long) : RecordedEvent

  data class Foreground(override val ageMillis: Long, val process: String, val isShell: Boolean) : RecordedEvent

  /** The app stopped showing the terminal here; what came before it, the user had already seen. */
  data class Detached(override val ageMillis: Long) : RecordedEvent
}

/** The events, oldest first; [cut] when older ones were dropped to stay within the log's bounds, and then the program in front where it was cut comes first. */
data class EventLog(val events: List<RecordedEvent>, val cut: Boolean)

object EventLogCodec {
  private const val STATUS: Byte = 1
  private const val PROMPT: Byte = 2
  private const val FOREGROUND: Byte = 3
  private const val DETACHED: Byte = 4

  fun encode(log: EventLog): ByteArray {
    val out = Writer()
    out.byte(if (log.cut) 1 else 0)
    out.int(log.events.size)
    for (event in log.events) {
      when (event) {
        is RecordedEvent.Status -> {
          out.byte(STATUS)
          out.long(event.ageMillis)
          out.int(event.state)
          out.int(event.kind)
          out.int(event.progress)
          listOf(event.id, event.app, event.title, event.message).forEach(out::string)
        }

        is RecordedEvent.Prompt -> {
          out.byte(PROMPT)
          out.long(event.ageMillis)
        }

        is RecordedEvent.Foreground -> {
          out.byte(FOREGROUND)
          out.long(event.ageMillis)
          out.string(event.process)
          out.byte(if (event.isShell) 1 else 0)
        }

        is RecordedEvent.Detached -> {
          out.byte(DETACHED)
          out.long(event.ageMillis)
        }
      }
    }
    return out.bytes()
  }

  fun decode(bytes: ByteArray): EventLog {
    val input = Reader(bytes)
    val cut = input.byte() == 1.toByte()
    val count = input.int()
    if (count !in 0..bytes.size) throw ProtocolException("bad count $count")
    val events = List(count) {
      when (val type = input.byte()) {
        STATUS -> RecordedEvent.Status(input.long(), input.int(), input.int(), input.int(), input.string(), input.string(), input.string(), input.string())
        PROMPT -> RecordedEvent.Prompt(input.long())
        FOREGROUND -> RecordedEvent.Foreground(input.long(), input.string(), input.byte() == 1.toByte())
        DETACHED -> RecordedEvent.Detached(input.long())
        else -> throw ProtocolException("unknown event type $type")
      }
    }
    if (!input.atEnd) throw ProtocolException("bytes left after the events")
    return EventLog(events, cut)
  }

  private class Writer {
    private var buffer = ByteArray(256)
    private var length = 0

    fun byte(value: Byte) {
      ensure(1)
      buffer[length++] = value
    }

    fun int(value: Int) {
      for (shift in 24 downTo 0 step 8) byte((value ushr shift).toByte())
    }

    fun long(value: Long) {
      for (shift in 56 downTo 0 step 8) byte((value ushr shift).toByte())
    }

    fun string(value: String) {
      val encoded = value.encodeToByteArray()
      int(encoded.size)
      ensure(encoded.size)
      encoded.copyInto(buffer, length)
      length += encoded.size
    }

    fun bytes(): ByteArray = buffer.copyOf(length)

    private fun ensure(more: Int) {
      if (length + more > buffer.size) buffer = buffer.copyOf(maxOf(length + more, buffer.size * 2))
    }
  }

  private class Reader(private val bytes: ByteArray) {
    private var at = 0

    val atEnd: Boolean get() = at == bytes.size

    fun byte(): Byte {
      if (at >= bytes.size) throw ProtocolException("events end early")
      return bytes[at++]
    }

    fun int(): Int {
      var value = 0
      repeat(4) { value = (value shl 8) or (byte().toInt() and 0xFF) }
      return value
    }

    fun long(): Long {
      var value = 0L
      repeat(8) { value = (value shl 8) or (byte().toLong() and 0xFF) }
      return value
    }

    fun string(): String {
      val size = int()
      if (size < 0 || size > bytes.size - at) throw ProtocolException("bad string length $size")
      return bytes.decodeToString(at, at + size).also { at += size }
    }
  }
}
