package io.github.mataku.nikol.mod

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The message that hands a mod's `event` the event [name] with [payload]. */
fun modEvent(name: String, payload: JsonObject): String =
  JsonObject(mapOf("event" to JsonObject(mapOf("name" to JsonPrimitive(name), "payload" to payload)))).toString()

fun modEvent(name: String, vararg payload: Pair<String, JsonElement>): String = modEvent(name, JsonObject(mapOf(*payload)))
