package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.project.Project
import io.github.mataku.nikol.app.project.ProjectId
import io.github.mataku.nikol.app.scheduler.SchedulerState

import io.github.mataku.nikol.terminal.runtime.ProgramStatus

import io.github.mataku.nikol.app.chrome.SIDEBAR_DEFAULT_WIDTH
import io.github.mataku.nikol.app.git.PanePlace
import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.settings.core.notice.NoticeKind
import io.github.mataku.nikol.app.persist.AgentApp
import io.github.mataku.nikol.app.persist.SavedAgent
import io.github.mataku.nikol.app.persist.SavedTab
import io.github.mataku.nikol.app.delegation.AgentRun
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.settings.core.terminal.ThemeProblem
import kotlin.jvm.JvmInline

@JvmInline
value class TerminalId(val value: Int)

@JvmInline
value class WorkspaceId(val value: Int)

@JvmInline
value class TabId(val value: Int)

@JvmInline
value class NoticeId(val value: Int)

// The names are taken when the notice is made, so that its text stays whole after the tab closes or the agent clears.
data class Notice(val id: NoticeId, val kind: NoticeKind, val tab: TabId, val agent: String, val workspace: String, val blocked: BlockedReason? = null)

/** What a blocked program waits for and why, in its own words: [message] is the program's text, already stripped of invisible characters. */
data class BlockedReason(val kind: ProgramStatus.Kind, val message: String)

/** A notice a lens showed with `notice.show`; it belongs to no tab, so it only goes away. Its ids are counted apart from [Notice]'s. */
/** What Nikol calls the thing a notice is from, shown beside its name so that a lens or an action named after an agent does not pass for one. */
const val LENS_LABEL = "lens"
const val ACTION_LABEL = "action"

data class LensNotice(val id: NoticeId, val lens: String, val text: String, val label: String = LENS_LABEL)

data class TerminalInfo(
  // Read only through titleTopic: a new title with the same topic is not stored, so the leading glyph here can be an old one.
  val title: String = "",
  val directory: String = "",
  val directoryHost: String = "",
  val process: String = "",
  val foregroundIsShell: Boolean = true,
  val agent: AgentRecords = AgentRecords(),
  // A restored agent has not started yet when the layout is next saved, so without this the saved session would be lost.
  val restoredAgent: SavedAgent? = null,
  val restoredTitle: RestoredTitle? = null,
  // The saved tab of a program kept in a server nikol could not use: saved as it was, so that a later launch finds the program and its session.
  val unreachable: SavedTab? = null,
  // Kept for the tab's lifetime, even when its run is not: a worker must not become a caller by outliving its run.
  val worker: Boolean = false,
  // Not read from the records when the shell comes back: the shell's next prompt ends them, and it reaches nikol before the foreground change does.
  val agentReportedSinceShell: Boolean = false,
  // Whether an agent stopping here has moved the tab and its workspace up since the user last typed here; see withAgentStopped.
  val stopMovedWorkspace: Boolean = false,
  val place: PanePlace? = null,
)

val TerminalInfo.runningAgent: AgentApp?
  get() = if (foregroundIsShell) null else agent.records.values.filterNot { it.ended }.firstNotNullOfOrNull { AgentApp.of(it.app) }

/** [updateRank] is higher the later the tab was updated among those of its workspace, by what updates a [Workspace], and 0 when it never was. */
data class Tab(val id: TabId, val terminal: TerminalId, val updateRank: Int = 0)

/** A tab of two or more panes; a tab of one pane has none. [focused] is the pane it comes back to. */
data class Split(val root: SplitNode, val focused: TabId) {
  init {
    require(root is SplitNode.Branch) { "a split needs two panes" }
    require(focused in root.leaves) { "pane ${focused.value} is not in the split" }
  }
}

/**
 * The project a workspace is open for, and the tab its orchestrator was started in, which may have closed since; null once the orchestrator exited or did not come back at a restart.
 * [startedAt] is when it was started, on the store's clock.
 */
data class WorkspaceProject(val id: ProjectId, val orchestrator: TabId?, val startedAt: Long = 0)

/**
 * [tabs] holds every pane, workers included; [activeTab] is the focused pane of the tab on screen.
 * [project] is set on the workspace a project is open in, which shows the project's title for its name.
 * [updateRank] is higher the later the workspace was updated, by the user typing in it or by an agent of its own stopping, and 0 when it never was.
 */
data class Workspace(
  val id: WorkspaceId,
  val tabs: List<Tab>,
  val activeTab: TabId,
  val name: String? = null,
  val splits: List<Split> = emptyList(),
  val updateRank: Int = 0,
  val project: WorkspaceProject? = null,
) {
  init {
    require(tabs.any { it.id == activeTab }) { "workspace ${id.value} has no tab ${activeTab.value}" }
    val panes = splits.flatMap { it.root.leaves }
    require(panes.size == panes.toSet().size) { "a pane is in two splits" }
    require(panes.all { pane -> tabs.any { it.id == pane } }) { "a split holds a pane the workspace does not" }
  }

  val activeTerminal: TerminalId get() = tabs.first { it.id == activeTab }.terminal
}

data class AppState(
  val terminals: Map<TerminalId, TerminalInfo> = emptyMap(),
  val workspaces: List<Workspace> = emptyList(),
  val activeWorkspace: WorkspaceId? = null,
  val quitting: Boolean = false,
  val overlays: Overlays = Overlays(),
  val settings: Settings = Settings(),
  val settingsLoad: SettingsLoad = SettingsLoad.OK,
  val notices: List<Notice> = emptyList(),
  val lensNotices: List<LensNotice> = emptyList(),
  // Not false at the start: a report arriving before the window's first focus event would stay unread in the workspace on screen.
  val windowFocused: Boolean = true,
  val theme: Theme = Theme.DEFAULT,
  val sidebarWidth: Int = SIDEBAR_DEFAULT_WIDTH,
  // Kept for the session only, by the user's choice; null and a missing id mean the default and the manifest's width.
  val panelLensWidth: Int? = null,
  val sideLensWidths: Map<String, Int> = emptyMap(),
  val themeProblem: ThemeProblem? = null,
  val systemDark: Boolean = true,
  val panelHidden: Boolean = false,
  val sideLens: String? = null,
  val runs: Map<RunId, AgentRun> = emptyMap(),
  /** The lowest id a new run may take: restored runs and the saved count keep ids from an earlier launch out of reach. */
  val nextRun: Int = 1,
  /** A worker's tab shown over its caller's; it is not a tab of its own in the tab bar. */
  val shownWorker: TabId? = null,
  val scheduler: SchedulerState = SchedulerState(),
  val projects: List<Project> = emptyList(),
  /** Whether the sidebar's section of projects sits below the other workspaces rather than above them. */
  val projectsBelow: Boolean = false,
) {
  val currentWorkspace: Workspace? get() = workspaces.firstOrNull { it.id == activeWorkspace }

  /** The terminal that takes input: the worker shown over its caller, or else the workspace's active tab. */
  val active: TerminalId? get() = shownWorkerTab?.terminal ?: currentWorkspace?.activeTerminal

  val shownWorkerTab: Tab?
    get() = shownWorker?.takeIf { it in workerTabs }?.let { worker -> currentWorkspace?.tabs?.firstOrNull { it.id == worker } }

  private val openTabs: Set<TabId> by lazy { workspaces.flatMapTo(HashSet()) { workspace -> workspace.tabs.map { it.id } } }

  /** Runs by the tab of the agent that started them, while both tabs are open. */
  val workers: Map<TabId, List<AgentRun>> by lazy {
    runs.values
      .filter { run -> run.caller != null && run.tab in openTabs && run.caller in openTabs }
      .sortedBy { it.id.value }
      .groupBy { it.caller!! }
  }

  internal val barNumbers: Map<TabId, Int> by lazy {
    workspaces.flatMap { workspace -> barTabs(workspace).mapIndexed { index, tab -> tab.id to index } }.toMap()
  }

  val workerTabs: Set<TabId> by lazy { workers.values.flatMapTo(HashSet()) { runs -> runs.map { it.tab } } }
}

/** What shows over the main window and closes when another opens; one at a time, so that one is never left drawn under the next. */
sealed interface Floating {
  data object Shortcuts : Floating

  // Made when the menu opens, for the line under Orchestrate with Agents; the role itself is not kept, since its instructions may be long.
  data class NewTabMenu(val orchestratorSummary: String) : Floating

  data class Popup(val lens: String) : Floating

  /** The question an action asks, by the number of its run; closing it answers the question with nothing, and the action goes on. */
  data class ActionQuestion(val run: Int) : Floating
}

// Not everything in Floating: the settings and About windows stay open beside the main window, the find bar stays while a popup is
// open, and the paste and close alerts can both wait when keys reach nikol before the first alert shows (NativeAlerts asks them in turn).
data class Overlays(
  val pendingPaste: PendingPaste? = null,
  val pendingClose: PendingClose? = null,
  val floating: Floating? = null,
  /** The page of the settings window, or null while it is closed. */
  val settingsWindow: SettingsPage? = null,
  val showingAbout: Boolean = false,
  /** The window with a project's form, or null while it is closed. */
  val projectForm: OpenProjectForm? = null,
  /** The window with a scheduled task's form, or null while it is closed. */
  val taskForm: OpenTaskForm? = null,
  val find: FindBar? = null,
  /** The ids of the lenses' text fields, such as the sidebar's for a workspace name, that took the keyboard and have not let go of it. */
  // A set rather than one flag: the field that takes the keyboard says so before the one that loses it lets go.
  val focusedLensFields: Set<String> = emptySet(),
) {
  val lensFieldFocused: Boolean get() = focusedLensFields.isNotEmpty()
  val showingShortcuts: Boolean get() = floating == Floating.Shortcuts
  val showingNewTabMenu: Boolean get() = floating is Floating.NewTabMenu
  val popupLens: String? get() = (floating as? Floating.Popup)?.lens
  val actionQuestion: Int? get() = (floating as? Floating.ActionQuestion)?.run

  /** Whether the frame of a popup is on screen, for a popup lens or for an action's question; a press outside it closes either. */
  val showingPopupFrame: Boolean get() = floating is Floating.Popup || floating is Floating.ActionQuestion
  val showingSettings: Boolean get() = settingsWindow != null
}

/**
 * The form for project [id], or for a new one without it; [problem] is why the last try to save it failed.
 * [folder] is the one of the tab that was on screen, which a new project starts with.
 * [wanted] is another project's form the user asked for meanwhile, which waits until the window says that nothing typed is lost.
 */
data class OpenProjectForm(val id: ProjectId?, val problem: String? = null, val folder: String? = null, val wanted: WantedProjectForm? = null)

data class WantedProjectForm(val id: ProjectId?)

/**
 * The form for the scheduled task named [base], or for a new one without it. [folder] is the one of the tab that was on screen, which a new task starts with.
 * [wanted] is another task's form the user asked for meanwhile, which waits until the window says that nothing typed is lost.
 */
data class OpenTaskForm(val base: String?, val folder: String? = null, val wanted: WantedTaskForm? = null)

data class WantedTaskForm(val base: String?)

fun AppState.withOverlays(change: (Overlays) -> Overlays): AppState = copy(overlays = change(overlays))

/** A page of the settings window; [OpenSettings][Command.OpenSettings] names the one to show. */
enum class SettingsPage { GENERAL, APPEARANCE, NOTIFICATIONS, KEYBOARD, ORCHESTRATION }

data class PendingPaste(val id: TerminalId, val text: String)

/** [wholeTab] closes every pane of [tab]'s tab, which asked because of [tab]. */
data class PendingClose(val tab: TabId, val wholeTab: Boolean = false)
