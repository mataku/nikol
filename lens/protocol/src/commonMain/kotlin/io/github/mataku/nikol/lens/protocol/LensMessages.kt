package io.github.mataku.nikol.lens.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

@Serializable
data class Hello(val version: Int, val sandboxFailure: String? = null)

/** What a lens is made with: its limits, as `LensLimits` gives them, and the values of `nikol.home` and `nikol.place`. */
@Serializable
data class OpenLens(
  val loadMillis: Long,
  val memoryBytes: Long,
  val replyChars: Int,
  val outputChars: Int,
  val home: String? = null,
  val place: String? = null,
)

@Serializable
data class Failure(val message: String, val stopped: Boolean)

/** A host function call: its name and its arguments, each a string or null, which is all the bootstrap passes. */
@Serializable
data class HostCall(val name: String, val args: List<String?>)

/** The value of a host function: a string, a boolean or null. */
@Serializable
data class Answer(val value: JsonElement)

/** The host functions whose value a lens waits for; the others are sent as [FrameKind.POST]. */
val ANSWERED_HOST_FUNCTIONS: Set<String> = setOf("readTextFile", "listFolder", "readData", "writeData")

/** The name of a [FrameKind.CALL] for the source of a file the lens imports. */
const val MODULE_CALL = "module"

/** Lenient about nothing: both sides write these with the same classes, so anything else is a broken peer. */
val LENS_SERVER_JSON = Json { encodeDefaults = false }

inline fun <reified T> encodeMessage(value: T): ByteArray = LENS_SERVER_JSON.encodeToString(value).encodeToByteArray()

/** Throws [FrameException] for a body that is not the message it should be. */
inline fun <reified T> decodeMessage(body: ByteArray): T = try {
  LENS_SERVER_JSON.decodeFromString<T>(body.decodeToString())
} catch (e: IllegalArgumentException) {
  throw FrameException("a malformed message: ${e.message?.take(200)}")
}

fun dispatchBody(millis: Long, message: String): ByteArray = longBytes(millis) + message.encodeToByteArray()

/** The time limit and the message of a [FrameKind.DISPATCH] body. */
fun decodeDispatch(body: ByteArray): Pair<Long, String> {
  if (body.size < 8) throw FrameException("a dispatch of ${body.size} bytes")
  return longAt(body, 0) to body.decodeToString(8, body.size)
}
