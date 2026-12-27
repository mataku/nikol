package io.github.mataku.nikol.lens.runtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

private const val MAX_LOG_LINES_PER_CALL = 100
private const val MAX_LOG_LINE_CHARS = 1_000

/**
 * The host functions a lens calls, by name, with the arguments the bootstrap passes: each a string, the fields of a call as JSON.
 * Shared by the engine in the app and the one in the lens server, so that a lens's arguments are read and checked the same way wherever it runs.
 */
internal class HostCalls(private val host: LensHost) {
  private var linesThisCall = 0

  /** Called before each load or dispatch: the limit on console lines is per call. */
  fun startCall() {
    linesThisCall = 0
  }

  /** The value of a host function the lens waits for: a string, a boolean or null. */
  fun answer(name: String, args: List<String?>): Any? = when (name) {
    "readTextFile" -> guarded(null) { args.text()?.let(host::readTextFile) }
    "listFolder" -> guarded(null) { args.text()?.let(host::listFolder) }
    "readData" -> guarded(null) { args.text()?.let(host::readData) }
    "writeData" -> guarded(false) { args.fields()?.let(::writeData) ?: false }
    "home" -> guarded(null) { host.home() }
    "place" -> guarded(null) { host.place() }
    else -> null
  }

  /** A host function the lens does not wait on. */
  fun post(name: String, args: List<String?>) {
    when (name) {
      "log" -> log(args.joinToString(" "))
      "watchFolder" -> guarded(Unit) { args.text()?.let(host::watchFolder) }
      "unwatchFolder" -> guarded(Unit) { args.text()?.let(host::unwatchFolder) }
      "timerAfter" -> guarded(Unit) { args.fields()?.let(::timerAfter) }
      "exec" -> guarded(Unit) { args.text()?.let(host::exec) }
      "writeExec" -> guarded(Unit) { args.fields()?.let(::writeExec) }
      "stopExec" -> guarded(Unit) { args.text()?.let(host::stopExec) }
      "run" -> guarded(Unit) { args.fields()?.let(::runCommand) }
    }
  }

  private fun timerAfter(fields: JsonObject) {
    val millis = fields["millis"]?.jsonPrimitive?.longOrNull ?: return
    host.timerAfter(millis, fields["id"]?.jsonPrimitive?.content ?: "")
  }

  private fun writeExec(fields: JsonObject) {
    host.writeExec(fields.text("id") ?: return, fields.text("text") ?: return)
  }

  private fun writeData(fields: JsonObject): Boolean = host.writeData(fields.text("path") ?: return false, fields.text("text") ?: return false)

  private fun runCommand(fields: JsonObject) {
    host.run(fields["name"]?.jsonPrimitive?.content ?: return, (fields["args"] as? JsonObject ?: JsonObject(emptyMap())).toString())
  }

  private fun List<String?>.text(): String? = getOrNull(0)

  private fun List<String?>.fields(): JsonObject? = text()?.let { Json.parseToJsonElement(it).jsonObject }

  private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

  // A host function that throws would hand an exception to the lens; it gets the fallback instead.
  private inline fun <T> guarded(fallback: T, body: () -> T): T = try {
    body()
  } catch (e: Exception) {
    fallback
  }

  // A lens that logs in a loop would otherwise fill the log file on every render.
  private fun log(line: String) {
    linesThisCall++
    when {
      linesThisCall <= MAX_LOG_LINES_PER_CALL -> guarded(Unit) { host.log(line.take(MAX_LOG_LINE_CHARS)) }
      linesThisCall == MAX_LOG_LINES_PER_CALL + 1 -> guarded(Unit) { host.log("(more lines of this call left out)") }
    }
  }
}
