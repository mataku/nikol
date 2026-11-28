package io.github.mataku.nikol.mod

import io.github.mataku.nikol.terminal.visibleText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

data class ModPopup(val width: Int = 640, val maxHeight: Double = 0.7)

data class ModSide(val width: Int = 360, val background: Boolean = false)

private const val MAX_BUTTON_LABEL = 12

data class ModButton(val icon: String? = null, val label: String? = null, val tooltip: String? = null, val svg: String? = null) {
  fun withSvg(read: (String) -> String?): ModButton? {
    if (icon == null || !isSvgIcon(icon)) return this
    val text = read(icon) ?: return label?.let { copy(icon = null, svg = null) }
    return copy(svg = text)
  }
}

/** Checks the text alone: a link inside the folder can still lead out of it, which the runtime checks when it reads. */
fun isModFilePath(path: String): Boolean = path.isNotEmpty() && !path.startsWith("/") && path.split('/').none { it == ".." }

fun isSvgIcon(name: String): Boolean = name.endsWith(".svg") && isModFilePath(name)

data class ModManifest(
  val name: String,
  val slot: String,
  val main: String,
  val enabled: Boolean,
  val popup: ModPopup? = null,
  val button: ModButton? = null,
  val side: ModSide? = null,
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
  if (!isModFilePath(main)) return null
  val slot = string("slot") ?: "right"
  return ModManifest(
    name = string("name") ?: folderName,
    slot = slot,
    main = main,
    enabled = (fields["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true,
    popup = if (slot == "popup") modPopup(fields["popup"] as? JsonObject) else null,
    button = if (slot == "popup" || slot == "right" || slot == "side") modButton(fields["button"] as? JsonObject) else null,
    side = if (slot == "side") modSide(fields["side"] as? JsonObject) else null,
  )
}

private fun modButton(fields: JsonObject?): ModButton? {
  fun string(key: String): String? = (fields?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(::visibleText)?.trim()?.ifEmpty { null }
  val icon = string("icon")?.takeIf { it in MOD_ICONS || isSvgIcon(it) }
  val label = string("label")?.take(MAX_BUTTON_LABEL)
  if (icon == null && label == null) return null
  return ModButton(icon, label, string("tooltip"))
}

private fun modSide(fields: JsonObject?): ModSide {
  val width = (fields?.get("width") as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
  val background = (fields?.get("background") as? JsonPrimitive)?.booleanOrNull ?: false
  return ModSide(width = width?.coerceIn(280, 640) ?: ModSide().width, background = background)
}

private fun modPopup(fields: JsonObject?): ModPopup {
  val default = ModPopup()
  fun number(key: String): JsonPrimitive? = (fields?.get(key) as? JsonPrimitive)?.takeIf { !it.isString }
  return ModPopup(
    width = number("width")?.intOrNull?.coerceIn(320, 1200) ?: default.width,
    maxHeight = number("maxHeight")?.doubleOrNull?.coerceIn(0.2, 0.9) ?: default.maxHeight,
  )
}
