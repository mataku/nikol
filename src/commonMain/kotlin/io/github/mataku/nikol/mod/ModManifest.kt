package io.github.mataku.nikol.mod

import io.github.mataku.nikol.terminal.visibleText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

data class ModPopup(val width: Int = 640, val maxHeight: Double = 0.7)

private const val MAX_BUTTON_LABEL = 12

data class ModButton(val icon: String? = null, val label: String? = null, val tooltip: String? = null)

data class ModManifest(
  val name: String,
  val slot: String,
  val main: String,
  val enabled: Boolean,
  val popup: ModPopup? = null,
  val button: ModButton? = null,
)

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
  val slot = string("slot") ?: "right"
  return ModManifest(
    name = string("name") ?: folderName,
    slot = slot,
    main = main,
    enabled = (fields["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true,
    popup = if (slot == "popup") modPopup(fields["popup"] as? JsonObject) else null,
    button = if (slot == "popup" || slot == "right") modButton(fields["button"] as? JsonObject) else null,
  )
}

private fun modButton(fields: JsonObject?): ModButton? {
  fun string(key: String): String? = (fields?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(::visibleText)?.trim()?.ifEmpty { null }
  val icon = string("icon")?.takeIf { it in MOD_ICONS }
  val label = string("label")?.take(MAX_BUTTON_LABEL)
  if (icon == null && label == null) return null
  return ModButton(icon, label, string("tooltip"))
}

private fun modPopup(fields: JsonObject?): ModPopup {
  val default = ModPopup()
  fun number(key: String): JsonPrimitive? = (fields?.get(key) as? JsonPrimitive)?.takeIf { !it.isString }
  return ModPopup(
    width = number("width")?.intOrNull?.coerceIn(320, 1200) ?: default.width,
    maxHeight = number("maxHeight")?.doubleOrNull?.coerceIn(0.2, 0.9) ?: default.maxHeight,
  )
}
