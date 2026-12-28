package io.github.mataku.nikol.lens.core

import io.github.mataku.nikol.lens.core.visibleText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/** A problem with [path], which is relative to the folder the lint was given; a [warning] names a risk the lens may take on purpose, and does not fail the lint. */
data class LintProblem(val path: String, val message: String, val warning: Boolean = false)

enum class FileState { REGULAR, MISSING, NOT_A_FILE, OUTSIDE }

data class FileInfo(val state: FileState, val size: Long = 0)

/** What the lint reads; every path is absolute. */
// A check asks these files alone, never the OS it runs on: a folder checked on Linux is used on macOS (docs/development/tooling.md, "The nikol command on Linux").
interface LensLintFiles {
  /** The names of the entries of [folder] that are folders, links to folders included; null when [folder] is not a folder. */
  fun folders(folder: String): List<String>?

  /** What [path] is once links are resolved; [FileState.OUTSIDE] when that leaves [root]. */
  fun info(path: String, root: String): FileInfo

  /** Null when [path] is not a regular file or is longer than [maxBytes]. */
  fun read(path: String, maxBytes: Long): String?
}

/** Loads a lens's main file as nikol does, without starting it. */
fun interface LensLoader {
  /** Null when [source] loads and calls `nikol.register`; otherwise what went wrong. [imported] reads a module by the name [lensModuleName] gave. */
  fun problem(source: String, imported: (String) -> String?): String?
}

/** The most a lens's main file and its modules may hold together for the lint to load them; nikol loads each of them up to this size. */
const val MAX_SCRIPT_BYTES = 8 * 1024 * 1024L

private const val MAX_LOAD_MESSAGE = 400

private const val MANIFEST = "manifest.json"

private val TOP_FIELDS = setOf("name", "slot", "main", "enabled", "popup", "button", "side", "sidebar", "permissions")
private val PERMISSION_FIELDS = setOf("exec", "webview", "directory")
private val COMMAND_FIELDS = setOf("program", "args", "directory")
private val SIDEBAR_FIELDS = setOf("layout")
private val POPUP_FIELDS = setOf("width", "maxHeight")
private val SIDE_FIELDS = setOf("width", "background", "closeButton")
private val BUTTON_FIELDS = setOf("icon", "label", "tooltip")

/**
 * Lints [folder], which is either one lens's folder (it holds a manifest.json) or a lenses folder; null when it is not a folder.
 * With a [loader], the main file of each enabled lens is loaded too.
 */
fun lintLenses(folder: String, files: LensLintFiles, loader: LensLoader? = null): List<LintProblem>? {
  val root = folder.trimEnd('/').ifEmpty { "/" }
  if (files.info("$root/$MANIFEST", root).state != FileState.MISSING) return lintLens(root, "", files, loader).problems
  val names = files.folders(root)?.sorted() ?: return null
  val problems = ArrayList<LintProblem>()
  val firstInSlot = HashMap<LensSlot, String>()
  for (name in names) {
    val linted = lintLens("$root/$name", "$name/", files, loader)
    problems += linted.problems
    val manifest = linted.manifest?.takeIf { it.enabled && it.slot.single } ?: continue
    val first = firstInSlot.getOrPut(manifest.slot) { name }
    if (first != name) problems += LintProblem("$name/$MANIFEST", "never loaded: Nikol loads only the first enabled lens with slot \"${manifest.slot.id}\" in name order, which is $first")
  }
  return problems
}

/** The manifests nikol can read in the lenses [folder], by folder name, in name order. */
fun lensManifests(folder: String, files: LensLintFiles): List<Pair<String, LensManifest>> {
  val root = folder.trimEnd('/').ifEmpty { "/" }
  return files.folders(root).orEmpty().sorted().mapNotNull { name ->
    val path = "$root/$name/$MANIFEST"
    val info = files.info(path, "$root/$name")
    if (info.state != FileState.REGULAR || info.size > MAX_MANIFEST_BYTES) return@mapNotNull null
    files.read(path, MAX_MANIFEST_BYTES)?.let { lensManifest(it, name) }?.let { name to it }
  }
}

private class Linted(val manifest: LensManifest?, val problems: List<LintProblem>)

private fun lintLens(folder: String, prefix: String, files: LensLintFiles, loader: LensLoader?): Linted {
  val manifestPath = "$prefix$MANIFEST"
  val info = files.info("$folder/$MANIFEST", folder)
  val text = when (info.state) {
    FileState.MISSING -> return Linted(null, listOf(LintProblem(prefix.ifEmpty { "." }, "no $MANIFEST, so Nikol skips this folder")))
    FileState.NOT_A_FILE -> return Linted(null, listOf(LintProblem(manifestPath, "not a regular file")))
    FileState.OUTSIDE -> return Linted(null, listOf(LintProblem(manifestPath, "leads outside the lens's folder")))
    FileState.REGULAR -> if (info.size > MAX_MANIFEST_BYTES) null else files.read("$folder/$MANIFEST", MAX_MANIFEST_BYTES)
  } ?: return Linted(null, listOf(LintProblem(manifestPath, "cannot be read or is larger than ${MAX_MANIFEST_BYTES / 1024} KiB")))
  val problems = manifestProblems(text).mapTo(ArrayList()) { LintProblem(manifestPath, it) }
  val manifest = lensManifest(text, folder.substringAfterLast('/'))
  manifest?.let(::anyArgsWarnings)?.forEach { problems += LintProblem(manifestPath, it, warning = true) }
  manifest?.let(::closeButtonWarning)?.let { problems += LintProblem(manifestPath, it, warning = true) }
  // A disabled lens is how the shipped footer is hidden, with a manifest and nothing else.
  if (manifest != null && manifest.enabled) {
    val mainProblems = fileProblems(folder, prefix, manifest.main, null, files)
    problems += mainProblems
    if (mainProblems.isEmpty() && loader != null) loadProblem(folder, manifest.main, files, loader)?.let { problems += LintProblem("$prefix${manifest.main}", it) }
    if (mainProblems.isEmpty()) problems += undeclaredProblems(folder, prefix, manifest, files)
    manifest.button?.icon?.takeIf(::isSvgIcon)?.let { problems += fileProblems(folder, prefix, it, MAX_SVG_BYTES, files) }
  }
  return Linted(manifest, problems)
}

private fun loadProblem(folder: String, main: String, files: LensLintFiles, loader: LensLoader): String? {
  val base = main.substringBeforeLast('/', "")
  var left = MAX_SCRIPT_BYTES
  // Modules are read and compiled outside the engine's time limit, so their sum is bounded here.
  fun script(name: String): String? {
    val path = if (base.isEmpty()) "$folder/$name" else "$folder/$base/$name"
    val info = files.info(path, folder)
    if (info.state != FileState.REGULAR || info.size > left) return null
    return files.read(path, left)?.also { left -= info.size }
  }
  val source = script(main.substringAfterLast('/')) ?: return "larger than ${MAX_SCRIPT_BYTES / 1024 / 1024} MiB or unreadable, so the lint did not load it"
  val problem = loader.problem(source, ::script) ?: return null
  return problem.take(MAX_LOAD_MESSAGE * 2).split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").take(MAX_LOAD_MESSAGE)
}

private fun fileProblems(folder: String, prefix: String, name: String, maxBytes: Long?, files: LensLintFiles): List<LintProblem> {
  val info = files.info("$folder/$name", folder)
  val message = when (info.state) {
    FileState.REGULAR -> if (maxBytes != null && info.size > maxBytes) "larger than ${maxBytes / 1024} KiB, so Nikol does not draw it" else null
    FileState.MISSING -> "does not exist"
    FileState.NOT_A_FILE -> "not a regular file"
    FileState.OUTSIDE -> "leads outside the lens's folder"
  }
  return listOfNotNull(message?.let { LintProblem("$prefix$name", it) })
}

/** The problems of a manifest's text alone, each as a message. */
fun manifestProblems(text: String): List<String> {
  val fields = try {
    Json.parseToJsonElement(text) as? JsonObject
  } catch (e: IllegalArgumentException) {
    return listOf("not valid JSON: ${e.message?.lineSequence()?.firstOrNull().orEmpty()}")
  } ?: return listOf("not a JSON object")
  val problems = ArrayList<String>()
  val effectiveSlot = topFieldProblems(fields, problems)
  section(fields, "popup", effectiveSlot?.hasPopup == true, "is read only when \"slot\" is \"popup\" or \"side\"", problems)?.let { popupProblems(it, problems) }
  section(fields, "side", effectiveSlot == LensSlot.SIDE, "is read only when \"slot\" is \"side\"", problems)?.let { sideProblems(it, problems) }
  section(fields, "sidebar", effectiveSlot == LensSlot.SIDEBAR, "is read only when \"slot\" is \"sidebar\"", problems)?.let { sidebarProblems(it, problems) }
  section(fields, "permissions", true, "", problems)?.let { permissionsProblems(it, problems) }
  section(fields, "button", effectiveSlot?.hasButton == true, "is read only when \"slot\" is ${LensSlot.entries.filter { it.hasButton }.map { it.id }.sorted().joinToString(" or ") { "\"$it\"" }}", problems)
    ?.let { buttonProblems(it, problems) }
  return problems
}

private fun topFieldProblems(fields: JsonObject, problems: MutableList<String>): LensSlot? {
  unknownFields(fields, TOP_FIELDS, "", problems)
  stringField(fields, "name", problems)?.let { if (it.isBlank()) problems += "\"name\" is empty" }
  val id = stringField(fields, "slot", problems)
  val slot = if (id == null) LensSlot.RIGHT else LensSlot.of(id)
  if (slot == null) problems += "\"slot\" must be one of ${LensSlot.entries.joinToString(", ") { it.id }}"
  stringField(fields, "main", problems)?.let { if (!isLensFilePath(it)) problems += "\"main\" must be a path inside the lens's folder" }
  if (fields["enabled"] != null && (fields["enabled"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == null) problems += "\"enabled\" must be true or false"
  return slot
}

private fun popupProblems(popup: JsonObject, problems: MutableList<String>) {
  unknownFields(popup, POPUP_FIELDS, "popup.", problems)
  wholeNumber(popup, "width", POPUP_WIDTHS, "popup.", problems)
  popup["maxHeight"]?.let { value ->
    val number = (value as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
    if (number == null || number !in POPUP_MAX_HEIGHTS) problems += "\"popup.maxHeight\" must be a number from ${POPUP_MAX_HEIGHTS.start} to ${POPUP_MAX_HEIGHTS.endInclusive}"
  }
}

private fun sideProblems(side: JsonObject, problems: MutableList<String>) {
  unknownFields(side, SIDE_FIELDS, "side.", problems)
  wholeNumber(side, "width", SIDE_WIDTHS, "side.", problems)
  listOf("background", "closeButton").forEach { key ->
    if (side[key] != null && (side[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == null) problems += "\"side.$key\" must be true or false"
  }
}

private fun closeButtonWarning(manifest: LensManifest): String? =
  if (manifest.side?.closeButton == false && manifest.button == null) {
    "\"side.closeButton\" is false but the lens has no \"button\", so Nikol shows the × anyway: it is then the only way to close the side"
  } else {
    null
  }

private fun sidebarProblems(sidebar: JsonObject, problems: MutableList<String>) {
  unknownFields(sidebar, SIDEBAR_FIELDS, "sidebar.", problems)
  val layout = sidebar["layout"] ?: return
  if ((layout as? JsonPrimitive)?.takeIf { it.isString }?.content !in SIDEBAR_LAYOUTS) problems += "\"sidebar.layout\" must be ${SIDEBAR_LAYOUTS.joinToString(" or ") { "\"$it\"" }}"
}

private fun permissionsProblems(permissions: JsonObject, problems: MutableList<String>) {
  unknownFields(permissions, PERMISSION_FIELDS, "permissions.", problems)
  when (val exec = permissions["exec"]) {
    null -> Unit
    is JsonObject -> commandProblems(exec, problems)
    else -> problems += "\"permissions.exec\" must name commands, such as {\"status\": {\"program\": \"git\", \"args\": [\"status\"]}}"
  }
  for (flag in listOf("webview", "directory")) {
    if (permissions[flag] != null && (permissions[flag] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == null) problems += "\"permissions.$flag\" must be true or false"
  }
}

private fun commandProblems(exec: JsonObject, problems: MutableList<String>) {
  exec.forEach { (name, value) ->
    if (!isCommandName(name)) {
      problems += "\"permissions.exec\" holds the command name \"${visibleText(name).take(MAX_COMMAND_NAME)}\", which must be 1 to $MAX_COMMAND_NAME visible characters"
      return@forEach
    }
    val path = "permissions.exec.$name"
    if (value !is JsonObject) {
      problems += "\"$path\" must be an object with \"program\" and \"args\""
      return@forEach
    }
    unknownFields(value, COMMAND_FIELDS, "$path.", problems)
    if ((value["program"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(::isProgramName) != true) problems += "\"$path.program\" must be a program name"
    when (val args = value["args"]) {
      null -> Unit
      is JsonArray -> when {
        args.any { (it as? JsonPrimitive)?.isString != true } -> problems += "\"$path.args\" must be a list of strings or \"$ANY_ARGS\""
        args.size > MAX_COMMAND_ARGS -> problems += "\"$path.args\" holds more than $MAX_COMMAND_ARGS arguments"
        LensCommand("", args.map { (it as JsonPrimitive).content }).mixesLists ->
          problems += "\"$path.args\" uses a parameter both as {name} and as {name...}, so Nikol leaves the command out"
      }
      else -> if ((args as? JsonPrimitive)?.takeIf { it.isString }?.content != ANY_ARGS) problems += "\"$path.args\" must be a list of strings or \"$ANY_ARGS\""
    }
    directoryProblem(path, value)?.let { problems += it }
  }
  if (exec.size > MAX_EXEC_PERMISSIONS) problems += "\"permissions.exec\" names more than $MAX_EXEC_PERMISSIONS commands, and Nikol reads only the first $MAX_EXEC_PERMISSIONS"
}

private fun directoryProblem(path: String, command: JsonObject): String? {
  val value = command["directory"] ?: return null
  val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
  val named = command["args"] !is JsonPrimitive
  return when {
    text != null && isCommandDirectory(text, named) ->
      // Only the folder's own parameter: a mix within "args" alone is reported for "args".
      if (named && LensCommand("", (command["args"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty(), text).let { it.directoryParam in it.lists }) {
        "\"$path.directory\" uses a parameter that \"$path.args\" takes as a list, so Nikol leaves the command out"
      } else {
        null
      }
    text != null && !named && PARAM.matchEntire(text) != null -> "\"$path.directory\" must be a path, since a command with \"args\": \"$ANY_ARGS\" takes no parameters"
    else -> "\"$path.directory\" must be an absolute path, a path from the home folder such as \"~/src\", or one parameter such as \"{folder}\""
  }
}

private fun anyArgsWarnings(manifest: LensManifest): List<String> = manifest.permissions.commands.filterValues { it.args == null }.map { (name, command) ->
  "the command \"$name\" runs ${command.program} with any arguments, which most programs can turn into running any command; list its arguments instead"
}

private fun buttonProblems(button: JsonObject, problems: MutableList<String>) {
  unknownFields(button, BUTTON_FIELDS, "button.", problems)
  val icon = buttonText(button, "icon", problems)
  val label = buttonText(button, "label", problems)
  buttonText(button, "tooltip", problems)
  if (icon != null && icon !in LENS_ICONS && !isSvgIcon(icon)) {
    problems += "\"button.icon\" must be one of ${LENS_ICONS.joinToString(", ")}, or an SVG file in the lens's folder"
  }
  if (label != null && label.length > MAX_BUTTON_LABEL) problems += "\"button.label\" is longer than $MAX_BUTTON_LABEL characters"
  if (icon == null && label == null) problems += "\"button\" needs \"icon\" or \"label\""
}

// Null for an empty text too, as lensManifest reads it.
private fun buttonText(button: JsonObject, key: String, problems: MutableList<String>): String? =
  stringField(button, key, problems, "button.")?.let(::visibleText)?.trim()?.ifEmpty { null }

private fun section(fields: JsonObject, key: String, read: Boolean, unread: String, problems: MutableList<String>): JsonObject? {
  val value = fields[key] ?: return null
  if (!read) {
    problems += "\"$key\" $unread"
    return null
  }
  return (value as? JsonObject) ?: null.also { problems += "\"$key\" must be an object" }
}

private fun unknownFields(fields: JsonObject, known: Set<String>, prefix: String, problems: MutableList<String>) {
  fields.keys.filter { it !in known }.forEach { problems += "unknown field \"$prefix$it\"" }
}

private fun stringField(fields: JsonObject, key: String, problems: MutableList<String>, prefix: String = ""): String? {
  val value: JsonElement = fields[key] ?: return null
  val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
  if (text == null) problems += "\"$prefix$key\" must be a string"
  return text
}

private fun wholeNumber(fields: JsonObject, key: String, range: IntRange, prefix: String, problems: MutableList<String>) {
  val value = fields[key] ?: return
  val number = (value as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
  if (number == null || number !in range) problems += "\"$prefix$key\" must be a whole number from ${range.first} to ${range.last}"
}
