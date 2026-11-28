package io.github.mataku.nikol.settings

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

val FONT_SIZES = 8..32

// fontFamily is null for the default font rather than "Menlo", so that a later change of the default reaches everyone who never picked one.
@Serializable
data class Settings(
  val fontFamily: String? = null,
  val fontSize: Int = 14,
  val copyOnSelect: Boolean = false,
  val restoreWorkspaces: Boolean = true,
  /** Only the shortcuts changed from their defaults, so that a later change of a default reaches everyone who never touched it. */
  val keys: List<KeyBinding> = emptyList(),
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class KeyBinding(
  val key: String? = null,
  val command: String = "",
  @EncodeDefault(EncodeDefault.Mode.NEVER) val args: JsonObject? = null,
)

fun Settings.normalized(): Settings = copy(
  fontFamily = fontFamily?.trim()?.ifEmpty { null },
  fontSize = fontSize.coerceIn(FONT_SIZES),
)

enum class SettingsLoad {
  OK,
  PARTIAL,

  // Never written over, so that a hand-edited file with a typo is not replaced by the defaults.
  UNREADABLE,
}

data class LoadedSettings(val settings: Settings, val load: SettingsLoad)

object SettingsCodec {
  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = true
    prettyPrint = true
  }

  fun load(text: String?): LoadedSettings {
    if (text == null) return LoadedSettings(Settings(), SettingsLoad.OK)
    decoded(text)?.let { return LoadedSettings(it.normalized(), SettingsLoad.OK) }
    val root = parsed(text) ?: return LoadedSettings(Settings(), SettingsLoad.UNREADABLE)
    val readable = root.filter { (key, value) -> decoded(JsonObject(mapOf(key to value))) != null }
    return LoadedSettings(json.decodeFromJsonElement<Settings>(JsonObject(readable)).normalized(), SettingsLoad.PARTIAL)
  }

  fun encode(settings: Settings): String = json.encodeToString(settings) + "\n"

  private fun decoded(text: String): Settings? = readOrNull { json.decodeFromString<Settings>(text) }

  private fun decoded(element: JsonElement): Settings? = readOrNull { json.decodeFromJsonElement<Settings>(element) }

  private fun parsed(text: String): JsonObject? = readOrNull { json.parseToJsonElement(text) as? JsonObject }

  private inline fun <T> readOrNull(read: () -> T): T? = try {
    read()
  } catch (_: SerializationException) {
    null
  } catch (_: IllegalArgumentException) {
    null
  }
}
