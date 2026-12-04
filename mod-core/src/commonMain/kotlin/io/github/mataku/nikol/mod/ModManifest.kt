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

const val MAX_BUTTON_LABEL = 12

/** Where a mod shows, by the value of "slot" in its manifest. */
enum class ModSlot(val id: String) {
  RIGHT("right"),
  SIDE("side"),
  FOOTER("footer"),
  SIDEBAR("sidebar"),
  POPUP("popup"),
  ;

  /** Loads only the first enabled mod in name order, rather than the one the user picks. */
  val single: Boolean get() = this == RIGHT || this == FOOTER || this == SIDEBAR

  /** Its mods may open as a popup: a popup mod always, a side mod when its manifest has a "popup" section. */
  val hasPopup: Boolean get() = this == POPUP || this == SIDE

  /** Its mods may have a button in the tab bar. */
  val hasButton: Boolean get() = this != FOOTER && this != SIDEBAR

  companion object {
    fun of(id: String): ModSlot? = entries.firstOrNull { it.id == id }
  }
}

val POPUP_WIDTHS = 320..1200

val POPUP_MAX_HEIGHTS = 0.2..0.9

val SIDE_WIDTHS = 280..640

/** The values a sidebar mod's manifest may give "sidebar.layout", as the settings name the layouts. */
val SIDEBAR_LAYOUTS = listOf("split", "nested")

/** The largest manifest.json nikol reads; a manifest of every field is a few hundred bytes. */
const val MAX_MANIFEST_BYTES = 64 * 1024L

/** The largest SVG file nikol reads for an icon. */
const val MAX_SVG_BYTES = 64 * 1024L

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
  val slot: ModSlot,
  val main: String,
  val enabled: Boolean,
  val popup: ModPopup? = null,
  val button: ModButton? = null,
  val side: ModSide? = null,
  /** The layout a sidebar mod asks for in place of the one in the settings, or null to follow the settings. */
  val sidebarLayout: String? = null,
)

/** Null when the text is not a manifest or names no slot nikol has; a [main] that leaves the mod's folder is refused here. */
fun modManifest(text: String, folderName: String): ModManifest? {
  val fields = try {
    Json.parseToJsonElement(text) as? JsonObject
  } catch (e: IllegalArgumentException) {
    null
  } ?: return null
  fun string(key: String): String? = (fields[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
  val main = string("main") ?: "main.js"
  if (!isModFilePath(main)) return null
  val slot = string("slot")?.let { ModSlot.of(it) ?: return null } ?: ModSlot.RIGHT
  return ModManifest(
    name = string("name")?.let(::visibleText)?.ifEmpty { null } ?: folderName,
    slot = slot,
    main = main,
    enabled = (fields["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true,
    popup = when (slot) {
      ModSlot.POPUP -> modPopup(fields["popup"] as? JsonObject)
      ModSlot.SIDE -> (fields["popup"] as? JsonObject)?.let(::modPopup)
      else -> null
    },
    button = if (slot.hasButton) modButton(fields["button"] as? JsonObject) else null,
    side = if (slot == ModSlot.SIDE) modSide(fields["side"] as? JsonObject) else null,
    sidebarLayout = sidebarLayout(slot, fields["sidebar"] as? JsonObject),
  )
}

private fun sidebarLayout(slot: ModSlot, fields: JsonObject?): String? =
  if (slot != ModSlot.SIDEBAR) null else (fields?.get("layout") as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it in SIDEBAR_LAYOUTS }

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
  return ModSide(width = width?.coerceIn(SIDE_WIDTHS) ?: ModSide().width, background = background)
}

private fun modPopup(fields: JsonObject?): ModPopup {
  val default = ModPopup()
  fun number(key: String): JsonPrimitive? = (fields?.get(key) as? JsonPrimitive)?.takeIf { !it.isString }
  return ModPopup(
    width = number("width")?.intOrNull?.coerceIn(POPUP_WIDTHS) ?: default.width,
    maxHeight = number("maxHeight")?.doubleOrNull?.coerceIn(POPUP_MAX_HEIGHTS) ?: default.maxHeight,
  )
}
