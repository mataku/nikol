package io.github.mataku.nikol.mod

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

data class ModManifest(val name: String, val slot: String, val main: String, val enabled: Boolean)

/** Null when the text is not a manifest; a [main] that leaves the mod's folder is refused here. */
fun modManifest(text: String, folderName: String): ModManifest? {
  val fields = try {
    Json.parseToJsonElement(text) as? JsonObject
  } catch (e: IllegalArgumentException) {
    null
  } ?: return null
  fun string(key: String): String? = (fields[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
  val main = string("main") ?: "main.js"
  if (main.startsWith("/") || main.split('/').any { it == ".." }) return null
  return ModManifest(
    name = string("name") ?: folderName,
    slot = string("slot") ?: "right",
    main = main,
    enabled = (fields["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true,
  )
}
