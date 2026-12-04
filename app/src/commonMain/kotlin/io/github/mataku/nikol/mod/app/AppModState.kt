package io.github.mataku.nikol.mod.app

import io.github.mataku.nikol.agent.AgentMark
import io.github.mataku.nikol.agent.AgentRow
import io.github.mataku.nikol.delegation.idle
import io.github.mataku.nikol.input.KeyAction
import io.github.mataku.nikol.input.KeyMap
import io.github.mataku.nikol.input.KeyRow
import io.github.mataku.nikol.mod.ModAgent
import io.github.mataku.nikol.mod.ModKey
import io.github.mataku.nikol.mod.ModSidebar
import io.github.mataku.nikol.mod.ModState
import io.github.mataku.nikol.settings.SidebarLayout
import io.github.mataku.nikol.state.runningAgent
import io.github.mataku.nikol.mod.ModTab
import io.github.mataku.nikol.mod.ModWorkspace
import io.github.mataku.nikol.persist.AGENT_TITLE_LIMIT
import io.github.mataku.nikol.persist.AgentApp
import io.github.mataku.nikol.persist.SavedAgent
import io.github.mataku.nikol.persist.isSessionId
import io.github.mataku.nikol.state.agentRows
import io.github.mataku.nikol.state.tabName
import io.github.mataku.nikol.state.workspaceName
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.barItems
import io.github.mataku.nikol.state.shownTabs
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.WorkspaceId
import io.github.mataku.nikol.terminal.singleLine
import io.github.mataku.nikol.terminal.visibleText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

// Terminal titles are left out: Claude Code turns a spinner in its title, and every turn would run every mod's render.
/**
 * [sessionOf] gives the session id of the agent running in a terminal, which agent-side mods use to name the files they write.
 * [sidebarLayout] is the layout the running sidebar mod's manifest asks for, which wins over the settings.
 */
fun modState(
  state: AppState,
  keys: KeyMap = KeyMap.DEFAULT,
  sidebarLayout: String? = null,
  sessionOf: (TerminalId, TerminalInfo) -> String? = { _, _ -> null },
): ModState {
  val runs = state.workers.values.flatten().associateBy { it.tab }
  val shownTabs = state.shownTabs()
  return ModState(
    workspaces = state.workspaces.map { workspace ->
      val groups = state.barItems(workspace).flatMap { item -> item.panes.map { it to item.panes.first().value } }.toMap()
      val shown = if (workspace.id == state.activeWorkspace) shownTabs else emptySet()
      ModWorkspace(
        id = workspace.id.value,
        name = state.workspaceName(workspace),
        active = workspace.id == state.activeWorkspace,
        tabs = workspace.tabs.map { tab ->
          val info = state.terminals[tab.terminal]
          ModTab(
            id = tab.id.value,
            name = state.tabName(workspace, tab),
            directory = info?.directory.orEmpty(),
            active = tab.id == workspace.activeTab,
            agents = info?.agentRows().orEmpty().map(::modAgent),
            session = info?.let { sessionOf(tab.terminal, it) }?.takeIf(::isSessionId),
            group = groups[tab.id],
            shown = tab.id in shown,
            place = info?.place?.name?.let { singleLine(it, MAX_PLACE_LENGTH) },
            branch = info?.place?.branch?.let { singleLine(it, MAX_PLACE_LENGTH) },
            startedBy = runs[tab.id]?.caller?.value,
            idleWorkers = state.workers[tab.id].orEmpty().count { it.idle },
            app = info?.runningAgent?.id ?: runs[tab.id]?.agent?.let(::visibleText)?.take(MAX_PLACE_LENGTH),
          )
        },
      )
    },
    focused = state.windowFocused,
    keys = keys.rows.map(::modKey),
    sidebar = ModSidebar(
      sidebarLayout ?: when (state.settings.sidebar.layout) {
        SidebarLayout.SPLIT -> "split"
        SidebarLayout.NESTED -> "nested"
      },
    ),
  )
}

private fun modKey(row: KeyRow): ModKey = when (val action = row.action) {
  is KeyAction.Builtin -> ModKey(action.command, row.description, row.label.ifEmpty { null })
  is KeyAction.Popup -> ModKey("mod.popup.toggle", visibleText(row.description), row.label.ifEmpty { null }, id = action.id)
}

private fun modAgent(row: AgentRow): ModAgent = ModAgent(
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
  children = row.children.map(::modAgent),
)

/**
 * Only these commands can be run by a mod; others, such as `terminal.paste.confirm`, would act without the user's say.
 * Those that close or rename need [byUser], set while the mod handles a click, a menu item or a key, so that a timer cannot close a workspace.
 */
fun modCommand(name: String, argsJson: String, byUser: Boolean = false, mod: String = ""): Command? {
  val args = try {
    Json.parseToJsonElement(argsJson) as? JsonObject
  } catch (e: IllegalArgumentException) {
    null
  } ?: return null
  val id = (args["id"] as? JsonPrimitive)?.intOrNull
  return when (name) {
    "workspace.select" -> id?.let { Command.SelectWorkspace(WorkspaceId(it)) }
    "tab.select" -> id?.let { Command.SelectTab(TabId(it)) }
    "mod.popup.close" -> Command.ClosePopup
    "mod.popup.toggle" -> (args["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.ifBlank { null }?.let(Command::TogglePopup)
    "app.shortcuts.toggle" -> Command.ToggleShortcuts
    "app.settings.open" -> Command.OpenSettings()
    "tab.create" -> Command.CreateTab()
    "workspace.create" -> Command.CreateWorkspace()
    "workspace.next" -> Command.NextWorkspace
    "workspace.previous" -> Command.PreviousWorkspace
    "clipboard.write" -> (args["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(Command::WriteClipboard)
    else -> if (byUser) userCommand(name, args, id, mod) else null
  }
}

private fun userCommand(name: String, args: JsonObject, id: Int?, mod: String): Command? = when (name) {
  "agent.resume" -> resumeCommand(args, mod)
  "workspace.close" -> id?.let { Command.CloseWorkspace(WorkspaceId(it)) }
  "tab.close" -> id?.let { Command.CloseTab(TabId(it)) }
  "workspace.rename" -> (args["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { text -> id?.let { Command.RenameWorkspace(WorkspaceId(it), text) } }
  "agent.run.closeIdle" -> id?.let { Command.CloseIdleWorkers(TabId(it)) }
  else -> null
}

private fun resumeCommand(args: JsonObject, mod: String): Command? {
  fun text(key: String) = (args[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
  val app = text("app")?.takeIf { AgentApp.of(it) != null } ?: return null
  val session = text("session")?.takeIf(::isSessionId) ?: return null
  val directory = text("directory")?.takeIf { it.startsWith("/") && it.length <= MAX_PATH_LENGTH && '\u0000' !in it } ?: return null
  val workspace = when (val given = args["workspace"]) {
    null, JsonNull -> null
    else -> (given as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.let(::WorkspaceId) ?: return null
  }
  val title = text("title")?.let { singleLine(it.take(AGENT_TITLE_LIMIT * 4), AGENT_TITLE_LIMIT) }
  return Command.ResumeAgent(SavedAgent(app, session, title = title), directory, workspace, mod)
}

/**
 * Why a resume a mod asked for must not open, or null.
 * A session open in a tab is refused, a worker's above all: resumed in an ordinary tab, a worker's conversation would run with the user's own defaults rather than a worker's, beside the worker still writing to it.
 * A folder that is not there is refused, since the shell would start in the home folder, where the agent would not find the session.
 */
fun resumeRefusal(command: Command.ResumeAgent, state: ModState?, isDirectory: (String) -> Boolean): String? {
  if (state?.workspaces.orEmpty().any { workspace -> workspace.tabs.any { it.session == command.agent.session } }) return "Could not resume the session: it is open in a tab"
  if (isDirectory(command.directory)) return null
  val folder = visibleText(command.directory.take(MAX_SHOWN_FOLDER * 4)).take(MAX_SHOWN_FOLDER)
  return "Could not resume the session: $folder is gone"
}

private const val MAX_SHOWN_FOLDER = 200

// macOS's PATH_MAX; a longer path names no folder a shell can start in.
private const val MAX_PATH_LENGTH = 1024

private const val MAX_PLACE_LENGTH = 200
