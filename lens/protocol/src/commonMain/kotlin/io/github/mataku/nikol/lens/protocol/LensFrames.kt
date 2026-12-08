package io.github.mataku.nikol.lens.protocol

/**
 * Raised whenever a frame or a message changes shape. [FrameKind.HELLO] and its body keep their shape in every version,
 * so that an app always learns the version of a lens server it started and can refuse one of another version.
 * Raised too when what a server promises changes: version 2 is the first in a sandbox, and the app takes a hello without `sandboxFailure` for a server in one, which a server of version 1 is not.
 */
const val LENS_SERVER_PROTOCOL_VERSION = 2

/** The bytes before a frame's body: its length (4), its kind (1) and the lens it is for (4), big-endian. */
const val FRAME_HEADER_BYTES = 9

/** The largest body either side accepts: a lens's reply is capped at a million characters, which UTF-8 makes at most four times as many bytes. */
const val MAX_FRAME_BODY_BYTES = 16 * 1024 * 1024

/** The most lenses one server runs at once, and so the most threads it makes: the app's slots and sides, with an old and a new version of each while one loads. */
const val MAX_LENSES = 32

/** The lens number of frames about the server as a whole, such as [FrameKind.HELLO]. */
const val SERVER_LENS = 0

enum class FrameKind(val code: Byte, val fromApp: Boolean) {
  /** From the server, first: its protocol version. */
  HELLO(1, fromApp = false),

  /** Makes a lens, with its limits and the values of `nikol.home` and `nikol.place`. */
  OPEN(2, fromApp = true),

  /** The lens's main file, to evaluate with the bootstrap. */
  LOAD(3, fromApp = true),

  /** A call's time limit and the JSON message the lens's `__dispatch` gets. */
  DISPATCH(4, fromApp = true),

  /** The value of a host function the lens called, or the source of a file it imports. */
  ANSWER(5, fromApp = true),

  /** Drops a lens, also while it waits for an answer. */
  CLOSE(6, fromApp = true),

  /** Asks how much memory the lens's QuickJS uses. */
  MEMORY(7, fromApp = true),

  /** The answer to a load or a dispatch: the lens's reply. */
  OK(10, fromApp = false),

  /** A load or a dispatch that failed, and whether the lens is stopped. */
  FAIL(11, fromApp = false),

  /** A host function whose value the lens waits for, or a file it imports. */
  CALL(12, fromApp = false),

  /** A host function the lens does not wait on. */
  POST(13, fromApp = false),

  /** The answer to [MEMORY]: 8 bytes. */
  MEMORY_USED(14, fromApp = false),
  ;

  companion object {
    private val byCode = entries.associateBy { it.code }

    fun of(code: Byte): FrameKind? = byCode[code]
  }
}

class FrameException(message: String) : Exception(message)

class FrameHeader(val kind: FrameKind, val lens: Int, val length: Int)

class Frame(val kind: FrameKind, val lens: Int, val body: ByteArray)

fun encodeFrame(kind: FrameKind, lens: Int, body: ByteArray): ByteArray {
  require(body.size <= MAX_FRAME_BODY_BYTES) { "a frame body of ${body.size} bytes is over $MAX_FRAME_BODY_BYTES" }
  val bytes = ByteArray(FRAME_HEADER_BYTES + body.size)
  putInt(bytes, 0, body.size)
  bytes[4] = kind.code
  putInt(bytes, 5, lens)
  body.copyInto(bytes, FRAME_HEADER_BYTES)
  return bytes
}

/** Reads a header, refusing a body over [MAX_FRAME_BODY_BYTES], an unknown kind, and a kind that the side reading it would itself send. */
fun decodeFrameHeader(bytes: ByteArray, readByApp: Boolean): FrameHeader {
  require(bytes.size >= FRAME_HEADER_BYTES)
  val length = intAt(bytes, 0)
  if (length < 0 || length > MAX_FRAME_BODY_BYTES) throw FrameException("a frame body of $length bytes")
  val kind = FrameKind.of(bytes[4]) ?: throw FrameException("an unknown frame kind ${bytes[4]}")
  if (kind.fromApp == readByApp) throw FrameException("a $kind frame from the wrong side")
  return FrameHeader(kind, intAt(bytes, 5), length)
}

fun longBytes(value: Long): ByteArray = ByteArray(8) { (value ushr (56 - it * 8)).toByte() }

fun longAt(bytes: ByteArray, offset: Int): Long = (0 until 8).fold(0L) { acc, i -> (acc shl 8) or (bytes[offset + i].toLong() and 0xff) }

private fun putInt(bytes: ByteArray, offset: Int, value: Int) {
  for (i in 0 until 4) bytes[offset + i] = (value ushr (24 - i * 8)).toByte()
}

private fun intAt(bytes: ByteArray, offset: Int): Int = (0 until 4).fold(0) { acc, i -> (acc shl 8) or (bytes[offset + i].toInt() and 0xff) }
