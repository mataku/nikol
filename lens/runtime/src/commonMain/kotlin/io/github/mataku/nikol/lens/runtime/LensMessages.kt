package io.github.mataku.nikol.lens.runtime

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The message that hands a lens's `event` the event [name] with [payload]. */
fun lensEvent(name: String, payload: JsonObject): String =
  JsonObject(mapOf("event" to JsonObject(mapOf("name" to JsonPrimitive(name), "payload" to payload)))).toString()

fun lensEvent(name: String, vararg payload: Pair<String, JsonElement>): String = lensEvent(name, JsonObject(mapOf(*payload)))

/**
 * [message] with the word that Nikol did not take the tree the lens gave last, such as one it refused or one too large to read.
 * The lens then draws and sends its tree whole rather than answering that it is the same: the same as a tree Nikol does not show is not what is on screen.
 */
fun lensAgain(message: String): String {
  val rest = message.trim().removePrefix("{").trimStart()
  return if (rest == "}") """{"again":true}""" else """{"again":true,$rest"""
}
