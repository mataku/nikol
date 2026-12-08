package io.github.mataku.nikol.lens.runtime

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The message that hands a lens's `event` the event [name] with [payload]. */
fun lensEvent(name: String, payload: JsonObject): String =
  JsonObject(mapOf("event" to JsonObject(mapOf("name" to JsonPrimitive(name), "payload" to payload)))).toString()

fun lensEvent(name: String, vararg payload: Pair<String, JsonElement>): String = lensEvent(name, JsonObject(mapOf(*payload)))
