package io.github.mataku.nikol.settings.core

import io.github.mataku.nikol.settings.core.input.KeyAction
import io.github.mataku.nikol.settings.core.input.actionOf
import io.github.mataku.nikol.settings.core.input.PopupLens
import io.github.mataku.nikol.settings.core.input.keyLayout
import io.github.mataku.nikol.settings.core.delegation.WorkerPermission
import io.github.mataku.nikol.settings.core.sound.BUILTIN_SOUNDS
import io.github.mataku.nikol.settings.core.sound.SoundRef
import io.github.mataku.nikol.settings.core.sound.isPlainFileName
import io.github.mataku.nikol.settings.core.terminal.BUILTIN_THEMES
import io.github.mataku.nikol.settings.core.terminal.MAX_THEME_BYTES
import io.github.mataku.nikol.settings.core.terminal.ThemeProblem
import io.github.mataku.nikol.settings.core.terminal.isThemeFileName
import io.github.mataku.nikol.settings.core.terminal.resolveTheme
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.serializer

/** A problem with [path], which is relative to the config folder the lint was given. */
data class SettingsProblem(val path: String, val message: String)

/** What the settings lint reads; every path is absolute, and links are followed, as nikol follows a dotfiles link. */
// A check asks these files alone, never the OS it runs on: a folder checked on Linux is used on macOS (docs/development/tooling.md, "The nikol command on Linux").
interface SettingsLintFiles {
  /** Null when [path] is not a regular file. */
  fun size(path: String): Long?

  /** Whether anything is at [path] once links are resolved, a folder or a named pipe included. */
  fun exists(path: String): Boolean

  /** Null when [path] is not a regular file or is longer than [maxBytes]. */
  fun read(path: String, maxBytes: Long): String?
}

private const val SETTINGS = "settings.json"
private const val MAX_MESSAGE = 300

/**
 * Lints `settings.json` in the config [folder] and the theme and sounds it names; a missing settings.json is nikol's defaults, so no problem.
 * With [popups], a shortcut to a popup lens that is not among them is reported too.
 */
fun lintSettings(folder: String, files: SettingsLintFiles, popups: List<PopupLens>? = null): List<SettingsProblem> {
  val root = folder.trimEnd('/').ifEmpty { "/" }
  val path = "$root/$SETTINGS"
  val size = files.size(path) ?: return if (files.exists(path)) listOf(SettingsProblem(SETTINGS, "not a regular file, so Nikol uses its defaults")) else emptyList()
  val text = if (size > MAX_SETTINGS_BYTES) null else files.read(path, MAX_SETTINGS_BYTES)
  text ?: return listOf(SettingsProblem(SETTINGS, "cannot be read or is larger than ${MAX_SETTINGS_BYTES / 1024} KiB"))
  val fields = try {
    Json.parseToJsonElement(text) as? JsonObject
  } catch (e: IllegalArgumentException) {
    return listOf(SettingsProblem(SETTINGS, "not valid JSON: ${firstLine(e.message)}"))
  } ?: return listOf(SettingsProblem(SETTINGS, "not a JSON object"))
  val messages = ArrayList<String>()
  unknownKeys(fields, serializer<Settings>().descriptor, "", messages)
  for ((key, value) in fields) {
    SettingsCodec.problemOf(JsonObject(mapOf(key to value)))?.let { messages += "\"$key\" cannot be read, so Nikol leaves it out: ${firstLine(it)}" }
  }
  val settings = SettingsCodec.load(text).settings
  messages += valueProblems(fields, settings, popups)
  val problems = messages.mapTo(ArrayList()) { SettingsProblem(SETTINGS, it.take(MAX_MESSAGE)) }
  problems += themeProblems(root, settings.theme, files)
  problems += soundProblems(root, settings.notices, files)
  return problems
}

private fun firstLine(message: String?): String = message.orEmpty().lineSequence().firstOrNull().orEmpty().take(MAX_MESSAGE)

// Taken from the serializers, so that a field added to Settings is known here without a list to keep in step.
@OptIn(ExperimentalSerializationApi::class)
private fun unknownKeys(element: JsonElement, descriptor: SerialDescriptor, at: String, messages: MutableList<String>) {
  when (descriptor.kind) {
    StructureKind.CLASS -> {
      val fields = element as? JsonObject ?: return
      for ((key, value) in fields) {
        val index = descriptor.getElementIndex(key)
        if (index < 0) messages += REMOVED_KEYS["$at$key"]?.let { "\"$at$key\" is no longer a setting, so Nikol leaves it out; $it" } ?: "unknown key \"$at$key\"" else unknownKeys(value, descriptor.getElementDescriptor(index), "$at$key.", messages)
      }
    }
    StructureKind.LIST -> (element as? JsonArray)?.forEachIndexed { index, item -> unknownKeys(item, descriptor.getElementDescriptor(0), "$at$index.", messages) }
    StructureKind.MAP -> (element as? JsonObject)?.forEach { (key, value) -> unknownKeys(value, descriptor.getElementDescriptor(1), "$at$key.", messages) }
    else -> Unit
  }
}

// Named apart from a mistyped key, so that a file written for an earlier Nikol says where the setting went.
private val REMOVED_KEYS = mapOf("interfaceFontSize" to "a header, footer or sidebar lens sets the size of its own text with fontSize")

private fun valueProblems(fields: JsonObject, settings: Settings, popups: List<PopupLens>?): List<String> = buildList {
  // Read from the file rather than settings, which holds the values after nikol brought them into range.
  fun outOfRange(key: String, range: IntRange) {
    val value = (fields[key] as? JsonPrimitive)?.content?.toIntOrNull() ?: return
    if (value !in range) add("\"$key\" must be from ${range.first} to ${range.last}; Nikol uses ${value.coerceIn(range)}")
  }
  outOfRange("fontSize", FONT_SIZES)
  outOfRange("interfaceLetterSpacing", INTERFACE_LETTER_SPACINGS)
  addAll(keyLayout(settings.keys, popups.orEmpty()).problems.map { "\"keys\": $it" })
  if (popups != null) {
    val known = popups.map { it.id }.toSet()
    settings.keys.mapNotNull { (actionOf(it) as? KeyAction.Popup)?.id }.filter { it !in known }.distinct()
      .forEach { add("\"keys\": lens.popup.toggle names \"$it\", but no enabled popup lens is in a folder of that name") }
  }
  for ((agent, id) in settings.workerPermissions.orEmpty()) {
    val choices = WorkerPermission.of(agent)
    when {
      choices.isEmpty() -> add("\"workerPermissions.$agent\": Nikol has worker permissions only for ${WorkerPermission.entries.map { it.agent }.distinct().joinToString(" and ")}")
      choices.none { it.id == id } -> add("\"workerPermissions.$agent\" must be one of ${choices.joinToString(", ") { it.id }}; Nikol uses ${WorkerPermission.narrowest(agent)?.id}")
    }
  }
  settings.workers.idleLimit?.takeIf { it < 1 }?.let { add("\"workers.idleLimit\" must be 1 or more, or null for no limit; Nikol uses 1") }
  for ((name, agent) in settings.agents.orEmpty()) {
    if (agent.program.isBlank()) add("\"agents.$name.program\" is empty")
  }
}

private fun themeProblems(root: String, theme: String?, files: SettingsLintFiles): List<SettingsProblem> {
  if (theme == null || theme in BUILTIN_THEMES) return emptyList()
  if (!isThemeFileName(theme)) return listOf(SettingsProblem(SETTINGS, "\"theme\" must be ${BUILTIN_THEMES.joinToString(", ")} or the name of a file in themes/"))
  val path = "themes/$theme"
  val read = { name: String -> files.read("$root/themes/$name", MAX_THEME_BYTES) }
  return when (val problem = resolveTheme(theme, systemDark = false, readFile = read).problem) {
    null -> emptyList()
    is ThemeProblem.Unreadable -> listOf(SettingsProblem(path, "cannot be read or is larger than ${MAX_THEME_BYTES / 1024} KiB, so Nikol uses the default theme"))
    is ThemeProblem.BadLines -> listOf(SettingsProblem(path, "Nikol cannot read line${if (problem.lines.size > 1) "s" else ""} ${problem.lines.take(20).joinToString(", ")}"))
  }
}

private fun soundProblems(root: String, notices: NoticeSettings, files: SettingsLintFiles): List<SettingsProblem> = buildList {
  for ((key, setting) in listOf("done" to notices.done, "error" to notices.error, "blocked" to notices.blocked)) {
    when (val sound = setting.sound) {
      is SoundRef.Builtin -> if (sound.name !in BUILTIN_SOUNDS) add(SettingsProblem(SETTINGS, "\"notices.$key.sound\": Nikol has no built-in sound \"${sound.name}\""))
      is SoundRef.User -> when {
        !isPlainFileName(sound.name) -> add(SettingsProblem(SETTINGS, "\"notices.$key.sound\" must name a file in sounds/"))
        files.size("$root/sounds/${sound.name}") == null -> add(SettingsProblem("sounds/${sound.name}", "does not exist, so the $key notice plays no sound"))
      }
      is SoundRef.System, null -> Unit
    }
  }
}
