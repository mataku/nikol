package io.github.mataku.nikol.app.docshots

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.app.delegation.AgentRun
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.app.delegation.RunPhase
import io.github.mataku.nikol.app.git.PanePlace
import io.github.mataku.nikol.settings.core.SidebarLayout
import io.github.mataku.nikol.settings.core.SidebarSettings
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Axis
import io.github.mataku.nikol.app.state.Floating
import io.github.mataku.nikol.app.state.Overlays
import io.github.mataku.nikol.app.state.Split
import io.github.mataku.nikol.app.state.SplitNode
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.app.terminal.GridSize
import io.github.mataku.nikol.app.terminal.ProgramStatus
import io.github.mataku.nikol.settings.core.terminal.Theme

/** One picture: the state the window shows, the screen of each terminal in it, and the example lenses turned on. */
class Scene(val state: AppState, val screens: Map<TerminalId, Screen>, val lenses: Set<String> = setOf(FOOTER))

class Screen(val program: String, val directory: String, val draw: (GridSize) -> String)

const val FOOTER = "footer"
const val MARKDOWN = "markdown"

// Narrower than the lens's own 560dp, so that the popup over the middle of the window leaves the notes in sight.
private const val MARKDOWN_WIDTH = 300

private const val HOME = "/Users/you"
private const val NIKOL = "$HOME/src/nikol"
private const val WEBSITE = "$HOME/src/website"
private const val DOTFILES = "$HOME/src/dotfiles"
private const val MINUTE = 60_000L

private const val CLAUDE_CODE = "claude-code"
private const val CODEX = "codex"

private class Pane(val info: TerminalInfo, val screen: Screen)

private fun shell(directory: String, branch: String) = Pane(
  TerminalInfo(title = directory.substringAfterLast('/'), directory = directory, process = ScriptedProcess.SHELL, place = PanePlace(directory.substringAfterLast('/'), branch)),
  Screen(ScriptedProcess.SHELL, directory, shellScreen(directory.substringAfterLast('/'), branch)),
)

private fun agent(app: String, title: String, state: ProgramStatus.State, minutesAgo: Long, directory: String, branch: String, draw: (GridSize) -> String, worker: Boolean = false): Pane {
  val kind = if (state == ProgramStatus.State.BLOCKED) ProgramStatus.Kind.PERMISSION else ProgramStatus.Kind.NONE
  val program = if (app == CLAUDE_CODE) "claude" else CODEX
  val records = AgentRecords().report(ProgramStatus(state, kind, null, "", app, "", ""), 1, at = System.currentTimeMillis() - minutesAgo * MINUTE)
  return Pane(
    TerminalInfo(title = title, directory = directory, process = program, foregroundIsShell = false, agent = records, worker = worker, place = PanePlace(directory.substringAfterLast('/'), branch)),
    Screen(program, directory, draw),
  )
}

private val FIND_BAR_TASK = "Add a find bar that searches the scrollback"

private val panes = mapOf(
  1 to agent(CLAUDE_CODE, "✳ Find bar for the terminal", ProgramStatus.State.WORKING, 3, NIKOL, "feature/find-bar", claudeCodeScreen(FIND_BAR_TASK, working = true)),
  2 to shell(NIKOL, "feature/find-bar"),
  3 to agent(CODEX, "Review the find bar | nikol", ProgramStatus.State.DONE, 6, NIKOL, "feature/find-bar", codexScreen("Review the change on feature/find-bar")),
  4 to shell(NIKOL, "develop"),
  5 to agent(CLAUDE_CODE, "✳ Landing page copy", ProgramStatus.State.BLOCKED, 12, WEBSITE, "main", claudeCodeAskingScreen()),
  6 to shell(DOTFILES, "main"),
)

private fun tab(id: Int) = Tab(TabId(id), TerminalId(id))

private fun workspaces(nikolTabs: List<Int> = listOf(1, 2, 3, 4), splits: List<Split> = emptyList()) = listOf(
  Workspace(WorkspaceId(1), nikolTabs.map(::tab), TabId(1), splits = splits),
  Workspace(WorkspaceId(2), listOf(tab(5)), TabId(5)),
  Workspace(WorkspaceId(3), listOf(tab(6)), TabId(6)),
)

private fun scene(state: AppState, panes: Map<Int, Pane>, lenses: Set<String> = setOf(FOOTER), theme: Theme = Theme.NEON): Scene {
  val terminals = panes.mapKeys { TerminalId(it.key) }
  val settings = state.settings.copy(sidebar = SidebarSettings(SidebarLayout.NESTED))
  return Scene(state.copy(terminals = terminals.mapValues { it.value.info }, theme = theme, settings = settings), terminals.mapValues { it.value.screen }, lenses)
}

// The agent beside a shell, so that the focused pane shows the prism line, which a tab of one pane does not.
private val agentBesideShell = Split(SplitNode.Branch(Axis.HORIZONTAL, 0.5f, SplitNode.Leaf(TabId(1)), SplitNode.Leaf(TabId(2))), focused = TabId(1))

private fun hero() = scene(AppState(workspaces = workspaces(splits = listOf(agentBesideShell)), activeWorkspace = WorkspaceId(1)), panes, theme = Theme.DEFAULT)

private fun orchestration(): Scene {
  val entry = agent(CLAUDE_CODE, "✳ Orchestrate the find bar", ProgramStatus.State.WORKING, 9, NIKOL, "develop", orchestratorScreen("Add a find bar to the terminal view; hand the change and its review to workers"))
  val implement = agent(CLAUDE_CODE, "✳ Implement the find bar", ProgramStatus.State.WORKING, 4, NIKOL, "feature/find-bar", claudeCodeScreen(FIND_BAR_TASK, working = true), worker = true)
  val review = agent(CODEX, "Review the find bar | nikol", ProgramStatus.State.DONE, 1, NIKOL, "feature/find-bar", codexScreen("Review the change on feature/find-bar"), worker = true)
  val now = System.currentTimeMillis()
  fun run(id: Int, app: String, tab: Int) = AgentRun(RunId(id), app, TabId(tab), TerminalId(tab), "/tmp/run-$id", reportsStatus = true, phaseSince = now, phase = RunPhase.WORKING, workspace = WorkspaceId(1), caller = TabId(1))
  val state = AppState(
    workspaces = workspaces(nikolTabs = listOf(1, 2, 4, 8, 9)),
    activeWorkspace = WorkspaceId(1),
    runs = mapOf(RunId(1) to run(1, CLAUDE_CODE, 8), RunId(2) to run(2, CODEX, 9)),
  )
  return scene(state, panes - 3 + mapOf(1 to entry, 8 to implement, 9 to review))
}

private fun lenses() = scene(
  AppState(workspaces = workspaces(), activeWorkspace = WorkspaceId(1), overlays = Overlays(floating = Floating.Popup("containers")), sideLens = MARKDOWN, sideLensWidths = mapOf(MARKDOWN to MARKDOWN_WIDTH)),
  panes,
  lenses = setOf(FOOTER, MARKDOWN, "containers", "preview"),
)

val SCENES: Map<String, () -> Scene> = mapOf(
  "hero" to ::hero,
  "orchestration" to ::orchestration,
  "lenses" to ::lenses,
)
