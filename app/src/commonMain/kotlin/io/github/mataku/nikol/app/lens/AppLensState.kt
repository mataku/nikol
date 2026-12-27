package io.github.mataku.nikol.app.lens

import kotlinx.serialization.json.booleanOrNull
import io.github.mataku.nikol.app.state.workspaceOfProject
import io.github.mataku.nikol.app.project.isProjectId
import io.github.mataku.nikol.app.project.ProjectId
import io.github.mataku.nikol.lens.runtime.LensProject
import io.github.mataku.nikol.app.agent.AgentMark
import io.github.mataku.nikol.app.agent.AgentRow
import io.github.mataku.nikol.app.delegation.idle
import io.github.mataku.nikol.settings.core.input.KeyAction
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.settings.core.input.KeyRow
import io.github.mataku.nikol.lens.runtime.LensAgent
import io.github.mataku.nikol.lens.runtime.LensHeader
import io.github.mataku.nikol.lens.runtime.LensKey
import io.github.mataku.nikol.lens.runtime.LensRun
import io.github.mataku.nikol.lens.runtime.LensSidebar
import io.github.mataku.nikol.lens.runtime.LensState
import io.github.mataku.nikol.settings.core.SidebarLayout
import io.github.mataku.nikol.settings.core.WorkspaceOrder
import io.github.mataku.nikol.app.state.runningAgent
import io.github.mataku.nikol.lens.runtime.LensTab
import io.github.mataku.nikol.lens.runtime.LensWorkspace
import io.github.mataku.nikol.app.persist.AGENT_TITLE_LIMIT
import io.github.mataku.nikol.app.persist.AgentApp
import io.github.mataku.nikol.app.persist.SavedAgent
import io.github.mataku.nikol.app.persist.isSessionId
import io.github.mataku.nikol.app.state.agentRows
import io.github.mataku.nikol.app.state.tabName
import io.github.mataku.nikol.app.state.namedWorkspaces
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.barItems
import io.github.mataku.nikol.app.state.shownTabs
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.app.terminal.singleLine
import io.github.mataku.nikol.lens.core.visibleText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

// Terminal titles are left out: Claude Code turns a spinner in its title, and every turn would run every lens's render.
/**
 * [sessionOf] gives the session id of the agent running in a terminal, which agent-side lenses use to name the files they write.
 * [sidebarLayout] is the layout the running sidebar lens's manifest asks for, which wins over the settings, and [header] what the header lens's buttons may open.
 */
fun lensState(
  state: AppState,
  keys: KeyMap = KeyMap.DEFAULT,
  sidebarLayout: String? = null,
  header: LensHeader = LensHeader(),
  sessionOf: (TerminalId, TerminalInfo) -> String? = { _, _ -> null },
): LensState {
  val runs = state.workers.values.flatten().associateBy { it.tab }
  val shownTabs = state.shownTabs()
  return LensState(
    workspaces = state.namedWorkspaces().map { (workspace, name) ->
      val groups = state.barItems(workspace).flatMap { item -> item.panes.map { it to item.panes.first().value } }.toMap()
      val shown = if (workspace.id == state.activeWorkspace) shownTabs else emptySet()
      LensWorkspace(
        id = workspace.id.value,
        name = name,
        active = workspace.id == state.activeWorkspace,
        tabs = workspace.tabs.map { tab ->
          val info = state.terminals[tab.terminal]
          LensTab(
            id = tab.id.value,
            name = state.tabName(workspace, tab),
            directory = info?.directory.orEmpty(),
            active = tab.id == workspace.activeTab,
            agents = info?.agentRows().orEmpty().map(::lensAgent),
            session = info?.let { sessionOf(tab.terminal, it) }?.takeIf(::isSessionId),
            group = groups[tab.id],
            shown = tab.id in shown,
            place = info?.place?.name?.let { singleLine(it, MAX_PLACE_LENGTH) },
            branch = info?.place?.branch?.let { singleLine(it, MAX_PLACE_LENGTH) },
            startedBy = runs[tab.id]?.caller?.value,
            idleWorkers = state.workers[tab.id].orEmpty().count { it.idle },
            app = info?.runningAgent?.id ?: runs[tab.id]?.agent?.let(::visibleText)?.take(MAX_PLACE_LENGTH),
            run = runs[tab.id]?.let { LensRun(it.id.value, it.role, it.task, it.resultPath, it.startedAt) },
            updateRank = tab.updateRank,
          )
        },
        project = workspace.project?.id?.value,
      )
    },
    projects = state.projects.map { LensProject(it.id.value, it.title, it.description, it.done, state.workspaceOfProject(it.id)?.id?.value) },
    focused = state.windowFocused,
    keys = keys.rows.map(::lensKey),
    sidebar = LensSidebar(
      sidebarLayout ?: when (state.settings.sidebar.layout) {
        SidebarLayout.SPLIT -> "split"
        SidebarLayout.NESTED -> "nested"
      },
      if (state.projectsBelow) listOf(WORKSPACES_SECTION, PROJECTS_SECTION) else listOf(PROJECTS_SECTION, WORKSPACES_SECTION),
    ),
    header = header,
    workspaceOrder = when (state.settings.workspaceOrder) {
      WorkspaceOrder.MANUAL -> "manual"
      WorkspaceOrder.RECENT -> "recent"
    },
  )
}

private fun lensKey(row: KeyRow): LensKey = when (val action = row.action) {
  is KeyAction.Builtin -> LensKey(action.command, row.description, row.label.ifEmpty { null })
  is KeyAction.Popup -> LensKey("lens.popup.toggle", visibleText(row.description), row.label.ifEmpty { null }, id = action.id)
  is KeyAction.Action -> LensKey("action.run", visibleText(row.description), row.label.ifEmpty { null }, id = action.id)
}

private fun lensAgent(row: AgentRow): LensAgent = LensAgent(
  app = row.app,
  name = visibleText(row.name),
  status = when (row.mark) {
    AgentMark.BLOCKED -> "blocked"
    AgentMark.ERROR_UNREAD -> "error"
    AgentMark.IDLE_UNREAD -> "done"
    AgentMark.WORKING -> "working"
    AgentMark.IDLE -> "idle"
  },
  unread = row.mark == AgentMark.ERROR_UNREAD || row.mark == AgentMark.IDLE_UNREAD,
  message = visibleText(row.message),
  since = row.stateSince,
  children = row.children.map(::lensAgent),
)

/**
 * Only these commands can be run by a lens; others, such as `terminal.paste.confirm`, would act without the user's say.
 * Those that close or rename need [byUser], set while the lens handles a click, a menu item or a key, so that a timer cannot close a workspace.
 */
fun lensCommand(name: String, argsJson: String, byUser: Boolean = false, lens: String = ""): Command? {
  val args = try {
    Json.parseToJsonElement(argsJson) as? JsonObject
  } catch (e: IllegalArgumentException) {
    null
  } ?: return null
  val id = (args["id"] as? JsonPrimitive)?.intOrNull
  return when (name) {
    "workspace.select" -> id?.let { Command.SelectWorkspace(WorkspaceId(it)) }
    "tab.select" -> id?.let { Command.SelectTab(TabId(it)) }
    "lens.popup.close" -> Command.ClosePopup
    "lens.popup.toggle" -> (args["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.ifBlank { null }?.let(Command::TogglePopup)
    "app.shortcuts.toggle" -> Command.ToggleShortcuts
    "app.settings.open" -> Command.OpenSettings()
    "tab.create" -> if (DIRECTORY in args) folder(args)?.takeIf { byUser }?.let { Command.CreateTab(directory = it) } else Command.CreateTab()
    "workspace.create" -> if (DIRECTORY in args) folder(args)?.takeIf { byUser }?.let { Command.CreateWorkspace(directory = it) } else Command.CreateWorkspace(byUser = byUser)
    "workspace.next" -> Command.NextWorkspace
    "workspace.previous" -> Command.PreviousWorkspace
    "clipboard.write" -> (args["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(Command::WriteClipboard)
    else -> if (byUser) userCommand(name, args, id, lens) else null
  }
}

private fun userCommand(name: String, args: JsonObject, id: Int?, lens: String): Command? = when (name) {
  "agent.resume" -> resumeCommand(args, lens)
  "workspace.close" -> id?.let { Command.CloseWorkspace(WorkspaceId(it)) }
  "tab.close" -> id?.let { Command.CloseTab(TabId(it)) }
  "workspace.rename" -> (args["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { text -> id?.let { Command.RenameWorkspace(WorkspaceId(it), text) } }
  "agent.run.closeIdle" -> id?.let { Command.CloseIdleWorkers(TabId(it)) }
  "workspace.move" -> id?.let { moved -> before(args)?.let { Command.MoveWorkspace(WorkspaceId(moved), it.value?.let(::WorkspaceId)) } }
  "settings.workspaceOrder.set" -> when ((args["order"] as? JsonPrimitive)?.takeIf { it.isString }?.content) {
    "manual" -> Command.SetWorkspaceOrder(WorkspaceOrder.MANUAL)
    "recent" -> Command.SetWorkspaceOrder(WorkspaceOrder.RECENT)
    else -> null
  }
  "tab.move" -> id?.let { moved -> before(args)?.let { Command.MoveTab(TabId(moved), it.value?.let(::TabId)) } }
  else -> projectCommand(name, args)
}

private fun projectCommand(name: String, args: JsonObject): Command? = when (name) {
  "project.open" -> projectId(args)?.let(Command::OpenProject)
  "project.form.open" -> if (args["id"] == null || args["id"] == JsonNull) Command.OpenProjectForm() else projectId(args)?.let(Command::OpenProjectForm)
  "project.done.set" -> projectId(args)?.let { project -> (args["done"] as? JsonPrimitive)?.booleanOrNull?.let { Command.SetProjectDone(project, it) } }
  "sidebar.section.move" -> sectionMove(args)
  else -> null
}

private const val PROJECTS_SECTION = "projects"
private const val WORKSPACES_SECTION = "workspaces"

private fun projectId(args: JsonObject): ProjectId? = (args["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf(::isProjectId)?.let(::ProjectId)

// The sidebar has two sections, so a move says only which of them ends up below.
private fun sectionMove(args: JsonObject): Command? {
  val moved = (args["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
  val other = when (moved) {
    PROJECTS_SECTION -> WORKSPACES_SECTION
    WORKSPACES_SECTION -> PROJECTS_SECTION
    else -> return null
  }
  val toEnd = when (val before = args["before"]) {
    null, JsonNull -> true
    else -> if ((before as? JsonPrimitive)?.takeIf { it.isString }?.content == other) false else return null
  }
  return Command.SetProjectsBelow((moved == PROJECTS_SECTION) == toEnd)
}

private class Before(val value: Int?)

// Wrapped so that a missing or null "before", the end, differs from one that names nothing, which refuses the move.
private fun before(args: JsonObject): Before? = when (val given = args["before"]) {
  null, JsonNull -> Before(null)
  else -> (given as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.let(::Before)
}

private fun resumeCommand(args: JsonObject, lens: String): Command? {
  fun text(key: String) = (args[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
  val app = text("app")?.takeIf { AgentApp.of(it) != null } ?: return null
  val session = text("session")?.takeIf(::isSessionId) ?: return null
  val directory = folder(args) ?: return null
  val workspace = when (val given = args["workspace"]) {
    null, JsonNull -> null
    else -> (given as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.let(::WorkspaceId) ?: return null
  }
  val title = text("title")?.let { singleLine(it.take(AGENT_TITLE_LIMIT * 4), AGENT_TITLE_LIMIT) }
  return Command.ResumeAgent(SavedAgent(app, session, title = title), directory, workspace, lens)
}

private const val DIRECTORY = "directory"

/** The folder a lens names for a shell to start in, or null when it is not an absolute path Nikol can open. */
private fun folder(args: JsonObject): String? =
  (args[DIRECTORY] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.startsWith("/") && it.length <= MAX_PATH_LENGTH && '\u0000' !in it }

/**
 * Why a tab or a workspace a lens asked for in a folder must not open, or null.
 * A folder that is not there is refused, since the shell would start in the home folder, and what the user does next would happen there; one that goes between this look and the start still does.
 */
fun openRefusal(command: Command, isDirectory: (String) -> Boolean): String? {
  val (directory, what) = when (command) {
    is Command.CreateTab -> command.directory to "tab"
    is Command.CreateWorkspace -> command.directory to "workspace"
    else -> return null
  }
  if (directory == null || isDirectory(directory)) return null
  return "Could not open a $what: ${shownFolder(directory)} is gone"
}

/** How long the look at a folder a lens named may take before what it was for is dropped. */
const val FOLDER_LOOK_MILLIS = 2_000L

/**
 * What to run for [command], which a lens asked for while it handled the user's click or key, once its folder was looked at: the command, a notice under [lens] that says why not, or null.
 * Null when the look took longer than [FOLDER_LOOK_MILLIS], as on a network mount that stopped answering: a tab that opens minutes after the click would take the keyboard from whatever the user does by then.
 */
fun afterFolderLook(command: Command, lens: String, state: LensState?, isDirectory: (String) -> Boolean, nanoTime: () -> Long): Command? {
  val asked = nanoTime()
  val refusal = (command as? Command.ResumeAgent)?.let { resumeRefusal(it, state, isDirectory) } ?: openRefusal(command, isDirectory)
  if (nanoTime() - asked > FOLDER_LOOK_MILLIS * 1_000_000) return null
  return if (refusal == null) command else Command.ShowLensNotice(lens, refusal)
}

private fun shownFolder(directory: String): String = visibleText(directory.take(MAX_SHOWN_FOLDER * 4)).take(MAX_SHOWN_FOLDER)

/**
 * Why a resume a lens asked for must not open, or null.
 * A session open in a tab is refused, a worker's above all: resumed in an ordinary tab, a worker's conversation would run with the user's own defaults rather than a worker's, beside the worker still writing to it.
 * A folder that is not there is refused, since the shell would start in the home folder, where the agent would not find the session.
 */
fun resumeRefusal(command: Command.ResumeAgent, state: LensState?, isDirectory: (String) -> Boolean): String? {
  if (state?.workspaces.orEmpty().any { workspace -> workspace.tabs.any { it.session == command.agent.session } }) return "Could not resume the session: it is open in a tab"
  if (isDirectory(command.directory)) return null
  return "Could not resume the session: ${shownFolder(command.directory)} is gone"
}

private const val MAX_SHOWN_FOLDER = 200

// macOS's PATH_MAX; a longer path names no folder a shell can start in.
private const val MAX_PATH_LENGTH = 1024

private const val MAX_PLACE_LENGTH = 200
