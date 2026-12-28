package io.github.mataku.nikol.settings.core

import io.github.mataku.nikol.settings.core.notice.NoticeKind
import io.github.mataku.nikol.settings.core.delegation.AgentDefinition
import io.github.mataku.nikol.settings.core.sound.SoundRef
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

val FONT_SIZES = 8..32

/** The largest settings.json nikol reads; a file with every setting changed is a few kilobytes. */
const val MAX_SETTINGS_BYTES = 256 * 1024L

// fontFamily is null for the default font rather than "Menlo", so that a later change of the default reaches everyone who never picked one.
@Serializable
data class Settings(
  val fontFamily: String? = null,
  val fontSize: Int = 14,
  val copyOnSelect: Boolean = false,
  val restoreWorkspaces: Boolean = true,
  /** Quit leaves the programs in the tabs running, for the next launch to connect to; Option turns Quit to the other way. */
  val keepProgramsOnQuit: Boolean = false,
  /** Only the shortcuts changed from their defaults, so that a later change of a default reaches everyone who never touched it. */
  val keys: List<KeyBinding> = emptyList(),
  val notices: NoticeSettings = NoticeSettings(),
  val interfaceFontFamily: String? = null,
  val interfaceLetterSpacing: Int = 0,
  val theme: String? = null,
  /** Only the agents added or changed, so that a later change of a default reaches everyone who never touched it. */
  val agents: Map<String, AgentDefinition>? = null,
  /** A `WorkerPermission` id by agent name, for the workers of `claude` and `codex`; an agent left out gets its default. */
  val workerPermissions: Map<String, String>? = null,
  val dockBadge: DockBadgeSettings = DockBadgeSettings(),
  val workers: WorkerSettings = WorkerSettings(),
  val sidebar: SidebarSettings = SidebarSettings(),
  // Not under sidebar: the menu and the keys follow it too, and a value Nikol cannot read there would drop the layout with it.
  val workspaceOrder: WorkspaceOrder = WorkspaceOrder.MANUAL,
  val scheduler: SchedulerSettings = SchedulerSettings(),
) {
  /** Whether Quit keeps the programs running: only while workspaces are restored, since a kept program comes back only through its saved tab. */
  val keepsProgramsOnQuit: Boolean get() = keepProgramsOnQuit && restoreWorkspaces
}

// Off by default: workers pile up in the agents' own session lists and prompt history, which the user found worse than workers not coming back after a restart.
// idleLimit is null for no limit; at least 1, since a caller reuses the worker that just gave its report.
@Serializable
data class WorkerSettings(val saveHistory: Boolean = false, val idleLimit: Int? = DEFAULT_IDLE_WORKERS)

const val DEFAULT_IDLE_WORKERS = 5

// Off by default and apart from the workers' switch: scheduled runs pile up in the agents' session lists as workers do, and one may want to resume a morning review but not the workers.
@Serializable
data class SchedulerSettings(val saveHistory: Boolean = false)

@Serializable
data class SidebarSettings(val layout: SidebarLayout = SidebarLayout.NESTED)

@Serializable
enum class SidebarLayout {
  @SerialName("nested")
  NESTED,

  @SerialName("split")
  SPLIT,
}

/** [MANUAL] is the order the user drags them into, new ones last; [RECENT] puts the one updated last first, by the user typing in it or by an agent in it stopping. */
@Serializable
enum class WorkspaceOrder {
  @SerialName("manual")
  MANUAL,

  @SerialName("recent")
  RECENT,
}

val IDLE_WORKER_LIMITS: List<Int?> = listOf(1, 2, 3, 5, 10, null)

// Not a field of `notices.blocked`: done and error would carry it unused, and the badge and the sound are turned off for different reasons.
@Serializable
data class DockBadgeSettings(val waitingAgents: Boolean = true, val lenses: Boolean = true)

@Serializable
data class NoticeSetting(val enabled: Boolean = true, val sound: SoundRef? = null)

@Serializable
data class NoticeSettings(
  val done: NoticeSetting = NoticeSetting(sound = SoundRef.Builtin("done")),
  val error: NoticeSetting = NoticeSetting(sound = SoundRef.Builtin("error")),
  val blocked: NoticeSetting = NoticeSetting(sound = SoundRef.Builtin("blocked")),
  // A switch rather than a NoticeSetting with a sound: a worker's done never plays one, since the agent that started it reports the result.
  val workerDone: Boolean = true,
) {
  operator fun get(kind: NoticeKind): NoticeSetting = when (kind) {
    NoticeKind.DONE -> done
    NoticeKind.ERROR -> error
    NoticeKind.BLOCKED -> blocked
  }

  fun with(kind: NoticeKind, setting: NoticeSetting): NoticeSettings = when (kind) {
    NoticeKind.DONE -> copy(done = setting)
    NoticeKind.ERROR -> copy(error = setting)
    NoticeKind.BLOCKED -> copy(blocked = setting)
  }
}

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
  interfaceFontFamily = interfaceFontFamily?.trim()?.ifEmpty { null },
  interfaceLetterSpacing = interfaceLetterSpacing.coerceIn(INTERFACE_LETTER_SPACINGS),
  theme = theme?.trim()?.ifEmpty { null },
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

  /** Why nikol cannot read [element] as settings, or null when it can; the problem a partial load drops the key for. */
  internal fun problemOf(element: JsonElement): String? = try {
    val _ = json.decodeFromJsonElement<Settings>(element)
    null
  } catch (e: SerializationException) {
    e.message ?: e.toString()
  } catch (e: IllegalArgumentException) {
    e.message ?: e.toString()
  }

  private fun parsed(text: String): JsonObject? = readOrNull { json.parseToJsonElement(text) as? JsonObject }

  private inline fun <T> readOrNull(read: () -> T): T? = try {
    read()
  } catch (_: SerializationException) {
    null
  } catch (_: IllegalArgumentException) {
    null
  }
}
