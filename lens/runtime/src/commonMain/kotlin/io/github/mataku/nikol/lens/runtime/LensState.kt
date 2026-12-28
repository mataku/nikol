package io.github.mataku.nikol.lens.runtime

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/** [since] is when the agent entered its [status], in milliseconds since 1970, or null when it never said; [children] are the agents it runs, such as subagents. */
@Serializable
data class LensAgent(
  val app: String,
  val name: String,
  val status: String,
  val unread: Boolean,
  val message: String,
  val since: Long? = null,
  val children: List<LensAgent> = emptyList(),
)

/**
 * What a worker was started for: [id] is the number `nikol agent` names the run by, [role] the role it was started with,
 * [task] the first line of the instruction it has now and [startedAt] when it got it, in milliseconds since 1970.
 * [resultPath] is where the worker writes its report, whether or not the file is there yet.
 */
@Serializable
data class LensRun(val id: Int, val role: String?, val task: String?, val resultPath: String, val startedAt: Long?)

@Serializable
/**
 * [group] names the tab bar item a pane sits in by the id of its first pane, and is null for a worker; [shown] is whether it is on screen.
 * [place] and [branch] are what the pane's header shows: the repository or folder its shell is in, and the branch checked out there.
 * [startedBy] is, for a worker, the tab of the agent that started it; [idleWorkers] counts this tab's workers that are done.
 * [app] is the coding agent running in the tab, or for a worker the one it was started as, even before it reports.
 * [run] is a worker's run, while its tab and its caller's are open.
 * [updateRank] is higher the later the tab was updated among those of its workspace, and 0 when it never was.
 */
data class LensTab(
  val id: Int,
  val name: String,
  val directory: String,
  val active: Boolean,
  val agents: List<LensAgent>,
  val session: String?,
  val group: Int? = null,
  val shown: Boolean = false,
  val place: String? = null,
  val branch: String? = null,
  val startedBy: Int? = null,
  val idleWorkers: Int = 0,
  val app: String? = null,
  val run: LensRun? = null,
  val updateRank: Int = 0,
)

@Serializable
data class LensWorkspace(
  val id: Int,
  val name: String,
  val active: Boolean,
  val tabs: List<LensTab>,
  /** The id of the project the workspace is open for, whose title is its [name]. */
  val project: String? = null,
)

/** [workspace] is the one the project is open in, or null while it is closed. Its instructions and folders are left out, as a lens has no use for them. */
@Serializable
data class LensProject(val id: String, val title: String, val description: String, val done: Boolean, val workspace: Int?)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class LensKey(
  val command: String,
  val description: String,
  val key: String?,
  @EncodeDefault(EncodeDefault.Mode.NEVER) val id: String? = null,
)

/** [layout] is `nested` or `split`: the settings' layout, or the one the running sidebar lens's manifest asks for. [sections] are its parts, from the top. */
@Serializable
data class LensSidebar(val layout: String = "nested", val sections: List<String> = listOf("projects", "workspaces"))

/**
 * Something a header button can open: [id] is what `ui.headerButton` names it by, and [kind] is `popup`, `side`, `panel` or `scheduler`.
 * [tooltip] is its manifest's, which a header button shows only when the header lens passes it on.
 */
@Serializable
data class LensHeaderItem(val id: String, val name: String, val kind: String, val tooltip: String? = null)

@Serializable
data class LensHeader(val items: List<LensHeaderItem> = emptyList())

/** [workspaces] are in the order the user sees them, which [workspaceOrder] names: `manual` or `recent`. */
@Serializable
data class LensState(
  val workspaces: List<LensWorkspace>,
  val focused: Boolean,
  val keys: List<LensKey> = emptyList(),
  val sidebar: LensSidebar = LensSidebar(),
  val header: LensHeader = LensHeader(),
  val workspaceOrder: String = "manual",
  val projects: List<LensProject> = emptyList(),
)

// Defaults are sent too: the guide gives each field's value for "none", such as `startedBy: null`, which a lens may compare against.
private val STATE_JSON = Json { encodeDefaults = true }

fun lensStateJson(state: LensState): String = STATE_JSON.encodeToString(serializer<LensState>(), state)

/**
 * A state shared by every lens runtime, with its JSON made at most once for all of them: the state changes several times a second while agents work,
 * and each runtime encoding it again would multiply that by the number of slots. Made only when a runtime with a lens loaded needs it.
 */
class SharedLensState(val state: LensState) {
  val json: String by lazy { lensStateJson(state) }
}
