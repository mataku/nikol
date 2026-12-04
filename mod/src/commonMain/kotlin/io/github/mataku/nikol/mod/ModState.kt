package io.github.mataku.nikol.mod

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/** [since] is when the agent entered its [status], in milliseconds since 1970, or null when it never said; [children] are the agents it runs, such as subagents. */
@Serializable
data class ModAgent(
  val app: String,
  val name: String,
  val status: String,
  val unread: Boolean,
  val message: String,
  val since: Long? = null,
  val children: List<ModAgent> = emptyList(),
)

@Serializable
/**
 * [group] names the tab bar item a pane sits in by the id of its first pane, and is null for a worker; [shown] is whether it is on screen.
 * [place] and [branch] are what the pane's header shows: the repository or folder its shell is in, and the branch checked out there.
 * [startedBy] is, for a worker, the tab of the agent that started it; [idleWorkers] counts this tab's workers that are done.
 * [app] is the coding agent running in the tab, or for a worker the one it was started as, even before it reports.
 */
data class ModTab(
  val id: Int,
  val name: String,
  val directory: String,
  val active: Boolean,
  val agents: List<ModAgent>,
  val session: String?,
  val group: Int? = null,
  val shown: Boolean = false,
  val place: String? = null,
  val branch: String? = null,
  val startedBy: Int? = null,
  val idleWorkers: Int = 0,
  val app: String? = null,
)

@Serializable
data class ModWorkspace(val id: Int, val name: String, val active: Boolean, val tabs: List<ModTab>)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ModKey(
  val command: String,
  val description: String,
  val key: String?,
  @EncodeDefault(EncodeDefault.Mode.NEVER) val id: String? = null,
)

/** [layout] is `split` or `nested`: the settings' layout, or the one the running sidebar mod's manifest asks for. */
@Serializable
data class ModSidebar(val layout: String = "split")

@Serializable
data class ModState(val workspaces: List<ModWorkspace>, val focused: Boolean, val keys: List<ModKey> = emptyList(), val sidebar: ModSidebar = ModSidebar())

// Defaults are sent too: the guide gives each field's value for "none", such as `startedBy: null`, which a mod may compare against.
private val STATE_JSON = Json { encodeDefaults = true }

fun modStateJson(state: ModState): String = STATE_JSON.encodeToString(serializer<ModState>(), state)
