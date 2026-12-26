package io.github.mataku.nikol.lens.core

import io.github.mataku.nikol.lens.core.visibleText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

data class LensPopup(val width: Int = 640, val maxHeight: Double = 0.7)

/** [closeButton] is the manifest's "side.closeButton", null when it gives none. */
data class LensSide(val width: Int = 360, val background: Boolean = false, val closeButton: Boolean? = null) {
  // A false closeButton is not obeyed without a tab-bar button: the × would then be the only way to close the side, and without it the side would stay open until Nikol quits.
  fun showsCloseButton(hasTabBarButton: Boolean): Boolean = !hasTabBarButton || closeButton == true
}

const val MAX_BUTTON_LABEL = 12

/** Where a lens shows, by the value of "slot" in its manifest. */
enum class LensSlot(val id: String) {
  RIGHT("right"),
  SIDE("side"),
  FOOTER("footer"),
  SIDEBAR("sidebar"),
  POPUP("popup"),
  HEADER("header"),
  ;

  /** Loads only the first enabled lens in name order, rather than the one the user picks. */
  val single: Boolean get() = this == RIGHT || this == FOOTER || this == SIDEBAR || this == HEADER

  /** Its lenses may open as a popup: a popup lens always, a side lens when its manifest has a "popup" section. */
  val hasPopup: Boolean get() = this == POPUP || this == SIDE

  /** Its lenses may have a button in the tab bar. */
  val hasButton: Boolean get() = this == RIGHT || this == SIDE || this == POPUP

  companion object {
    fun of(id: String): LensSlot? = entries.firstOrNull { it.id == id }
  }
}

val POPUP_WIDTHS = 320..1200

val POPUP_MAX_HEIGHTS = 0.2..0.9

val SIDE_WIDTHS = 280..640

/** The values a sidebar lens's manifest may give "sidebar.layout", as the settings name the layouts. */
val SIDEBAR_LAYOUTS = listOf("split", "nested")

/** The largest manifest.json nikol reads; a manifest of every field is a few hundred bytes. */
const val MAX_MANIFEST_BYTES = 64 * 1024L

/** The largest SVG file nikol reads for an icon. */
const val MAX_SVG_BYTES = 64 * 1024L

data class LensButton(val icon: String? = null, val label: String? = null, val tooltip: String? = null, val svg: String? = null) {
  fun withSvg(read: (String) -> String?): LensButton? {
    if (icon == null || !isSvgIcon(icon)) return this
    val text = read(icon) ?: return label?.let { copy(icon = null, svg = null) }
    return copy(svg = text)
  }
}

/** Checks the text alone: a link inside the folder can still lead out of it, which the runtime checks when it reads. */
fun isLensFilePath(path: String): Boolean = path.isNotEmpty() && !path.startsWith("/") && path.split('/').none { it == ".." }

fun isSvgIcon(name: String): Boolean = name.endsWith(".svg") && isLensFilePath(name)

/** The most commands one lens may name in "permissions.exec". */
const val MAX_EXEC_PERMISSIONS = 32

const val MAX_PROGRAM_NAME = 256

const val MAX_COMMAND_NAME = 64

/** The most arguments one command may list. */
const val MAX_COMMAND_ARGS = 64

/** The value of a command's "args" that lets the lens pass any arguments. */
const val ANY_ARGS = "*"

/** The most values a lens may pass for one list parameter. */
const val MAX_LIST_VALUES = 256

internal val PARAM = Regex("""\{([A-Za-z_][A-Za-z0-9_]*)(\.\.\.)?\}""")

/**
 * A program a lens may run: with exactly [args], where an argument that is only `{name}` takes the value the lens passes for name, or with any arguments when [args] is null.
 * An argument that is only `{name...}` takes a list of values, each one argument of its own, so that a command can take as many files or folders as the lens has.
 * A parameter fills a whole argument and never part of one, so that an argument such as docker's `{{json .}}` stays as written.
 * [directory] is the folder the program runs in, a path or only `{name}`, for which the lens passes the folder; null for the home folder.
 */
data class LensCommand(val program: String, val args: List<String>?, val directory: String? = null) {
  /** The parameter that names the folder the program runs in, when [directory] is one. */
  val directoryParam: String? = directory?.let { PARAM.matchEntire(it) }?.groupValues?.get(1)

  val params: Set<String> = args.orEmpty().mapNotNullTo(LinkedHashSet()) { PARAM.matchEntire(it)?.groupValues?.get(1) }.also { names -> directoryParam?.let(names::add) }

  /** The parameters that take a list. */
  val lists: Set<String> = args.orEmpty().mapNotNullTo(LinkedHashSet()) { arg -> PARAM.matchEntire(arg)?.takeIf { it.groups[2] != null }?.groupValues?.get(1) }

  /** Whether a parameter is written both as one value and as a list, which Nikol cannot fill. */
  internal val mixesLists: Boolean
    get() = directoryParam in lists || args.orEmpty().any { arg -> PARAM.matchEntire(arg)?.let { it.groups[2] == null && it.groupValues[1] in lists } == true }
}

/**
 * Whether [text] can be a command's "directory": only `{name}`, for a command that takes parameters ([named]), or an absolute path or one from the home folder (`~/`).
 * A list parameter is none: a program runs in one folder.
 */
internal fun isCommandDirectory(text: String, named: Boolean): Boolean {
  val param = PARAM.matchEntire(text)
  if (param != null) return named && param.groups[2] == null
  return (text.startsWith("/") || text == "~" || text.startsWith("~/")) && text.length <= MAX_PARAM_CHARS && visibleText(text) == text && text.none { it.isISOControl() }
}

/**
 * What a lens may ask of Nikol beyond drawing and reading files: the commands it may run, which `ui.terminal` needs too, and whether it may show a web page.
 * A lens without them runs with every other undeclared lens in one lens server; a lens with them runs in a server of its own, so that one taken over gets only its own.
 */
/** [commands] holds the manifest's "permissions.exec" by name; [directory] is whether the lens may open a tab or a workspace in a folder it names. */
data class LensPermissions(val commands: Map<String, LensCommand> = emptyMap(), val webview: Boolean = false, val directory: Boolean = false) {
  val declared: Boolean get() = commands.isNotEmpty() || webview || directory
}

data class LensManifest(
  val name: String,
  val slot: LensSlot,
  val main: String,
  val enabled: Boolean,
  val popup: LensPopup? = null,
  val button: LensButton? = null,
  val side: LensSide? = null,
  /** The layout a sidebar lens asks for in place of the one in the settings, or null to follow the settings. */
  val sidebarLayout: String? = null,
  val permissions: LensPermissions = LensPermissions(),
)

/** Null when the text is not a manifest or names no slot nikol has; a [main] that leaves the lens's folder is refused here. */
fun lensManifest(text: String, folderName: String): LensManifest? {
  val fields = try {
    Json.parseToJsonElement(text) as? JsonObject
  } catch (e: IllegalArgumentException) {
    null
  } ?: return null
  fun string(key: String): String? = (fields[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
  val main = string("main") ?: "main.js"
  if (!isLensFilePath(main)) return null
  val slot = string("slot")?.let { LensSlot.of(it) ?: return null } ?: LensSlot.RIGHT
  return LensManifest(
    name = string("name")?.let(::visibleText)?.ifEmpty { null } ?: visibleText(folderName),
    slot = slot,
    main = main,
    enabled = (fields["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true,
    popup = when (slot) {
      LensSlot.POPUP -> lensPopup(fields["popup"] as? JsonObject)
      LensSlot.SIDE -> (fields["popup"] as? JsonObject)?.let(::lensPopup)
      else -> null
    },
    button = if (slot.hasButton) lensButton(fields["button"] as? JsonObject) else null,
    side = if (slot == LensSlot.SIDE) lensSide(fields["side"] as? JsonObject) else null,
    sidebarLayout = sidebarLayout(slot, fields["sidebar"] as? JsonObject),
    permissions = lensPermissions(fields["permissions"] as? JsonObject),
  )
}

// Compared with the program a lens runs as it is written: a name the settings would show without its invisible characters is left out, so that what the user reads is what is allowed.
private fun lensPermissions(fields: JsonObject?): LensPermissions {
  val commands = (fields?.get("exec") as? JsonObject)?.entries.orEmpty().asSequence()
    .filter { (name, _) -> isCommandName(name) }
    .mapNotNull { (name, value) -> (value as? JsonObject)?.let(::lensCommand)?.let { name to it } }
    .take(MAX_EXEC_PERMISSIONS)
    .toMap()
  fun flag(key: String) = (fields?.get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: false
  return LensPermissions(commands, flag("webview"), flag("directory"))
}

internal fun isProgramName(name: String): Boolean = name.isNotEmpty() && name.length <= MAX_PROGRAM_NAME && visibleText(name) == name

internal fun isCommandName(name: String): Boolean = name.isNotEmpty() && name.length <= MAX_COMMAND_NAME && visibleText(name) == name

private fun lensCommand(fields: JsonObject): LensCommand? {
  val program = (fields["program"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf(::isProgramName) ?: return null
  val args = when (val value = fields["args"]) {
    null -> emptyList()
    is JsonPrimitive -> if (value.isString && value.content == ANY_ARGS) null else return null
    is JsonArray -> value.map { (it as? JsonPrimitive)?.takeIf { arg -> arg.isString }?.content ?: return null }.takeIf { it.size <= MAX_COMMAND_ARGS } ?: return null
    else -> return null
  }
  val directory = when (val value = fields["directory"]) {
    null -> null
    else -> (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { isCommandDirectory(it, named = args != null) } ?: return null
  }
  return LensCommand(program, args, directory).takeIf { !it.mixesLists }
}

private fun sidebarLayout(slot: LensSlot, fields: JsonObject?): String? =
  if (slot != LensSlot.SIDEBAR) null else (fields?.get("layout") as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it in SIDEBAR_LAYOUTS }

private fun lensButton(fields: JsonObject?): LensButton? {
  fun string(key: String): String? = (fields?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(::visibleText)?.trim()?.ifEmpty { null }
  val icon = string("icon")?.takeIf { it in LENS_ICONS || isSvgIcon(it) }
  val label = string("label")?.take(MAX_BUTTON_LABEL)
  if (icon == null && label == null) return null
  return LensButton(icon, label, string("tooltip"))
}

private fun lensSide(fields: JsonObject?): LensSide {
  val width = (fields?.get("width") as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
  val background = (fields?.get("background") as? JsonPrimitive)?.booleanOrNull ?: false
  val closeButton = (fields?.get("closeButton") as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
  return LensSide(width = width?.coerceIn(SIDE_WIDTHS) ?: LensSide().width, background = background, closeButton = closeButton)
}

private fun lensPopup(fields: JsonObject?): LensPopup {
  val default = LensPopup()
  fun number(key: String): JsonPrimitive? = (fields?.get(key) as? JsonPrimitive)?.takeIf { !it.isString }
  return LensPopup(
    width = number("width")?.intOrNull?.coerceIn(POPUP_WIDTHS) ?: default.width,
    maxHeight = number("maxHeight")?.doubleOrNull?.coerceIn(POPUP_MAX_HEIGHTS) ?: default.maxHeight,
  )
}
