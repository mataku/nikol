package io.github.mataku.nikol.app.persist

import io.github.mataku.nikol.app.chrome.sidebarWidth
import io.github.mataku.nikol.app.delegation.isSavedRoleName
import io.github.mataku.nikol.app.project.isProjectId
import io.github.mataku.nikol.app.state.workspaceNameInput
import io.github.mataku.nikol.app.terminal.singleLine
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.serializer

enum class AgentApp(val id: String, val label: String, val program: String) {
  CLAUDE_CODE("claude-code", "Claude Code", "claude"),
  CODEX("codex", "Codex", "codex"),
  ;

  companion object {
    fun of(id: String): AgentApp? = entries.firstOrNull { it.id == id }
  }
}

const val AGENT_TITLE_LIMIT = 256

// A tree at its own limit sits under the workspace, its splits and the split itself.
private const val MAX_JSON_DEPTH = MAX_SPLIT_DEPTH + 16

@Serializable
data class SavedAgent(val app: String, val session: String? = null, val since: Long? = null, val title: String? = null)

/** A worker's run, so that the agent that started it can still wait for it and steer it after a restart. */
@Serializable
data class SavedRun(
  val id: Int,
  val agent: String,
  val folder: String,
  /** The tab of the agent that started the run, by its place in the same workspace. */
  val callerTab: Int,
  val model: String? = null,
  val effort: String? = null,
  /** Where nikol started the worker, rather than where its tab last was, which a program can report. */
  val directory: String? = null,
  // The task is left out on purpose: it is a line of the prompt, which can hold a secret as a command line can.
  val role: String? = null,
)

@Serializable
data class SavedTab(
  val directory: String? = null,
  val agent: SavedAgent? = null,
  val worker: Boolean = false,
  val run: SavedRun? = null,
  /** The terminal server's id for the terminal, by which the tab finds its program again when it kept running while nikol was closed. */
  val live: String? = null,
  /** Higher the later the tab was updated among those of its workspace, and 0 when it never was. */
  val updateRank: Int = 0,
)

@Serializable
data class SavedWorkspace(
  val activeTab: Int = 0,
  val tabs: List<SavedTab>,
  val name: String? = null,
  val splits: List<SavedSplit> = emptyList(),
  /** Higher the later the workspace was updated, and 0 when it never was. */
  val updateRank: Int = 0,
  val project: SavedProject? = null,
)

/** The project a workspace was open for, by its id, and the place of its orchestrator's tab, or null when that tab had closed. */
@Serializable
data class SavedProject(val id: String, val orchestratorTab: Int? = null)

@Serializable
data class SavedLayout(
  val version: Int = VERSION,
  val activeWorkspace: Int = 0,
  val workspaces: List<SavedWorkspace> = emptyList(),
  val sidebarWidth: Int? = null,
  val nextRun: Int? = null,
  val projectsBelow: Boolean = false,
) {
  companion object {
    const val VERSION = 1
  }
}

sealed interface LayoutLoad {
  data object Missing : LayoutLoad

  data class Loaded(val layout: SavedLayout) : LayoutLoad

  data object Unusable : LayoutLoad
}

private val SESSION_ID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

fun isSessionId(text: String): Boolean = SESSION_ID.matches(text)

fun SavedAgent.normalized(): SavedAgent? {
  if (AgentApp.of(app) == null) return null
  return copy(session = session?.takeIf(::isSessionId), since = since?.takeIf { it > 0 }, title = title?.let { singleLine(it, AGENT_TITLE_LIMIT) })
}

// A run's folder is checked again on the disk when it is restored; this only drops what can never be one.
fun SavedRun.normalized(): SavedRun? =
  takeIf { id > 0 && callerTab >= 0 && folder.startsWith("/") && agent.isNotEmpty() }?.copy(directory = directory?.takeIf { it.startsWith("/") }, role = role?.takeIf(::isSavedRoleName))

fun SavedTab.normalized(): SavedTab = SavedTab(
  directory = directory?.takeIf { it.startsWith("/") },
  agent = agent?.normalized(),
  worker = worker || run != null,
  run = run?.normalized(),
  live = live?.takeIf(LIVE_ID::matches),
  updateRank = updateRank,
)

private val LIVE_ID = Regex("[0-9a-f]{32}")

// Counted anew from 1 at each launch, so that typing, which takes the highest rank plus one, cannot overflow whatever the file says.
private fun countedAnew(ranks: List<Int>): Map<Int, Int> =
  ranks.filter { it > 0 }.distinct().sorted().withIndex().associate { (index, rank) -> rank to index + 1 }

fun SavedLayout.normalized(): SavedLayout {
  val kept = workspaces.withIndex().filter { it.value.tabs.isNotEmpty() }
  val active = kept.indexOfFirst { it.index == activeWorkspace }.coerceAtLeast(0)
  // Only the first tab naming a kept terminal connects to it: two tabs on one terminal would both read its output and type into it, and closing either would end the other's program.
  val claimedLive = HashSet<String>()
  // Two workspaces of one project would each start an orchestrator, and both would write its notes.
  val claimedProjects = HashSet<String>()
  val ranks = countedAnew(kept.map { it.value.updateRank })
  return SavedLayout(
    version = SavedLayout.VERSION,
    activeWorkspace = active,
    workspaces = kept.map { (_, workspace) ->
      val tabRanks = countedAnew(workspace.tabs.map { it.updateRank })
      val tabs = workspace.tabs.map { tab -> tab.normalized().copy(updateRank = tabRanks[tab.updateRank] ?: 0).let { if (it.live == null || claimedLive.add(it.live)) it else it.copy(live = null) } }
      SavedWorkspace(
        activeTab = workspace.activeTab.takeIf { it in workspace.tabs.indices } ?: 0,
        tabs = tabs,
        name = workspace.name?.let(::workspaceNameInput),
        splits = normalizedSplits(workspace.splits, tabs),
        updateRank = ranks[workspace.updateRank] ?: 0,
        project = workspace.project?.takeIf { isProjectId(it.id) && claimedProjects.add(it.id) }?.let { it.copy(orchestratorTab = it.orchestratorTab?.takeIf { at -> tabs.getOrNull(at)?.worker == false }) },
      )
    },
    sidebarWidth = sidebarWidth?.let(::sidebarWidth),
    nextRun = nextRun?.takeIf { it > 0 },
    projectsBelow = projectsBelow,
  )
}

fun SavedAgent.resumeInput(): String? {
  val id = session?.takeIf(::isSessionId)
  return when (AgentApp.of(app)) {
    AgentApp.CLAUDE_CODE -> if (id == null) "claude --resume\r" else "claude --resume $id\r"
    AgentApp.CODEX -> if (id == null) "codex resume\r" else "codex resume $id\r"
    null -> null
  }
}

object LayoutCodec {
  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
    prettyPrint = true
  }

  fun load(text: String?): LayoutLoad {
    if (text == null) return LayoutLoad.Missing
    return try {
      val root = json.parseToJsonElement(text) as? JsonObject ?: return LayoutLoad.Unusable
      val version = root["version"]?.jsonPrimitive?.int ?: return LayoutLoad.Unusable
      if (version > SavedLayout.VERSION) return LayoutLoad.Unusable
      if (root.depth() > MAX_JSON_DEPTH) return LayoutLoad.Unusable
      LayoutLoad.Loaded(json.decodeFromJsonElement(serializer<SavedLayout>(), root).normalized())
    } catch (_: SerializationException) {
      LayoutLoad.Unusable
    } catch (_: IllegalArgumentException) {
      LayoutLoad.Unusable
    }
  }

  // Decoding a split's tree recurses once per level, so a file nested deep enough would overflow the stack before the tree's own limit is checked.
  private fun JsonElement.depth(): Int {
    var deepest = 0
    val open = ArrayDeque(listOf(this to 1))
    while (open.isNotEmpty()) {
      val (element, depth) = open.removeLast()
      deepest = maxOf(deepest, depth)
      when (element) {
        is JsonObject -> element.values.forEach { open.addLast(it to depth + 1) }
        is JsonArray -> element.forEach { open.addLast(it to depth + 1) }
        else -> Unit
      }
    }
    return deepest
  }

  fun encode(layout: SavedLayout): String = json.encodeToString(serializer<SavedLayout>(), layout) + "\n"
}

/** The place of the active tab, or of its caller when the active tab is a worker, so that a worker never becomes a tab of its own to split. */
fun SavedWorkspace.activeOrCaller(): Int = tabs[activeTab].let { if (it.worker) it.run?.callerTab else null } ?: activeTab

/** Whether [run], saved in this workspace's tab [index], has a caller that comes back as an agent: only that caller can wait for the worker. */
fun SavedWorkspace.callerResumes(run: SavedRun, index: Int): Boolean {
  // A project's orchestrator starts anew and knows nothing of the workers of the one before.
  if (project?.orchestratorTab == run.callerTab) return false
  val caller = tabs.getOrNull(run.callerTab)?.takeIf { run.callerTab != index } ?: return false
  return !caller.worker && caller.agent?.resumeInput() != null
}

/** The layout with only the tabs [keep] accepts, by their places in the saved layout, and every place that points at a tab moved to match. */
fun SavedLayout.keepingTabs(keep: (workspace: Int, tab: Int) -> Boolean): SavedLayout {
  val kept = workspaces.mapIndexed { w, workspace -> workspace.tabs.indices.filter { keep(w, it) } }
  val keptWorkspaces = workspaces.indices.filter { kept[it].isNotEmpty() }
  return copy(
    activeWorkspace = keptWorkspaces.indexOf(activeWorkspace).coerceAtLeast(0),
    workspaces = keptWorkspaces.map { w ->
      val workspace = workspaces[w]
      val places = kept[w].withIndex().associate { (place, index) -> index to place }
      SavedWorkspace(
        activeTab = places[workspace.activeTab] ?: 0,
        tabs = kept[w].map { index ->
          val tab = workspace.tabs[index]
          tab.copy(run = tab.run?.let { run -> places[run.callerTab]?.let { run.copy(callerTab = it) } })
        },
        name = workspace.name,
        splits = workspace.splits.mapNotNull { it.moved(places) },
        updateRank = workspace.updateRank,
        project = workspace.project?.let { it.copy(orchestratorTab = places[it.orchestratorTab]) },
      )
    },
  )
}
