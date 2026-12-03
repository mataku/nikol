package io.github.mataku.nikol.mod.app

import io.github.mataku.nikol.input.PopupMod
import io.github.mataku.nikol.input.keyMap
import io.github.mataku.nikol.mod.ModKey
import io.github.mataku.nikol.mod.ModState
import io.github.mataku.nikol.settings.KeyBinding
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import io.github.mataku.nikol.mod.ModTab
import io.github.mataku.nikol.mod.ModWorkspace

import io.github.mataku.nikol.agent.AgentRecords
import io.github.mataku.nikol.git.PanePlace
import io.github.mataku.nikol.state.AppState
import io.github.mataku.nikol.state.Axis
import io.github.mataku.nikol.state.Split
import io.github.mataku.nikol.state.SplitNode
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.state.Tab
import io.github.mataku.nikol.state.TabId
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.TerminalInfo
import io.github.mataku.nikol.state.Workspace
import io.github.mataku.nikol.state.WorkspaceId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppModStateTest {
  private val state = AppState(
    terminals = mapOf(
      TerminalId(1) to TerminalInfo(title = "⠋ fixing", directory = "/Users/me/nikol", process = "fish"),
      TerminalId(2) to TerminalInfo(directory = "/Users/me/dotfiles", process = "vim", foregroundIsShell = false),
    ),
    workspaces = listOf(Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1)), Tab(TabId(2), TerminalId(2))), activeTab = TabId(2))),
    activeWorkspace = WorkspaceId(1),
  )

  @Test
  fun showsWorkspacesAndTabsAsTheSidebarNamesThem() {
    assertEquals(
      ModState(
        workspaces = listOf(
          ModWorkspace(
            1,
            "nikol",
            active = true,
            tabs = listOf(
              ModTab(1, "fish", "/Users/me/nikol", active = false, agents = emptyList(), session = null, group = 1, shown = false),
              ModTab(2, "vim", "/Users/me/dotfiles", active = true, agents = emptyList(), session = null, group = 2, shown = true),
            ),
          ),
        ),
        focused = true,
      ),
      modState(state).copy(keys = emptyList()),
    )
  }

  @Test
  fun panesOfASplitTabShareTheirGroupAndAreAllShown() {
    val root = SplitNode.Branch(Axis.HORIZONTAL, 0.5f, SplitNode.Leaf(TabId(2)), SplitNode.Leaf(TabId(1)))
    val split = state.copy(workspaces = state.workspaces.map { it.copy(splits = listOf(Split(root, TabId(2)))) })
    val tabs = modState(split).workspaces.single().tabs
    assertEquals(listOf(2, 2), tabs.map { it.group })
    assertEquals(listOf(true, true), tabs.map { it.shown })
    assertEquals(listOf(false, true), tabs.map { it.active })
  }

  @Test
  fun eachTabCarriesThePlaceAndBranchItsHeaderShows() {
    val placed = state.copy(terminals = state.terminals + (TerminalId(1) to TerminalInfo(place = PanePlace("nikol", "feature/\u200Bx"))))
    val tab = modState(placed).workspaces.single().tabs.first()
    assertEquals("nikol" to "feature/x", tab.place to tab.branch)
  }

  // Claude Code turns a spinner in front of its topic; the agent's name, which the title feeds, must not change with it.
  @Test
  fun aTurningSpinnerInTheTitleLeavesTheStateEqual() {
    val working = AgentRecords().report(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""), 1)
    fun titled(title: String) = state.copy(
      terminals = state.terminals + (TerminalId(1) to state.terminals.getValue(TerminalId(1)).copy(title = title, agent = working, foregroundIsShell = false)),
    )
    val states = listOf("⠋ fixing the build", "⠙ fixing the build", "✳ fixing the build").map { modState(titled(it)) }

    assertEquals("fixing the build", states.first().workspaces.single().tabs.first().agents.single().name)
    assertEquals(1, states.distinct().size)
  }

  @Test
  fun carriesTheSessionIdOfTheAgentInATab() {
    val id = "7a9412ae-d34d-4fa9-9053-1dcc88c96070"
    val tabs = modState(state) { terminal, _ -> if (terminal == TerminalId(2)) id else null }.workspaces.single().tabs
    assertEquals(listOf(null, id), tabs.map { it.session })
  }

  // A mod builds file paths from the id, so anything else, such as "../x", never reaches it.
  @Test
  fun leavesOutASessionIdOfAnotherShape() {
    val tabs = modState(state) { _, _ -> "../secret" }.workspaces.single().tabs
    assertEquals(listOf(null, null), tabs.map { it.session })
  }

  @Test
  fun aModMaySelectAWorkspaceOrATab() {
    assertEquals(Command.SelectWorkspace(WorkspaceId(2)), modCommand("workspace.select", """{"id":2}"""))
    assertEquals(Command.SelectTab(TabId(5)), modCommand("tab.select", """{"id":5}"""))
    assertEquals(Command.ClosePopup, modCommand("mod.popup.close", "{}"))
  }

  @Test
  fun aModMayRunWhatTheUserRunsByKeyWithoutLosingWork() {
    assertEquals(Command.ToggleShortcuts, modCommand("app.shortcuts.toggle", "{}"))
    assertEquals(Command.OpenSettings(), modCommand("app.settings.open", "{}"))
    assertEquals(Command.CreateTab(), modCommand("tab.create", "{}"))
    assertEquals(Command.CreateWorkspace(), modCommand("workspace.create", "{}"))
    assertEquals(Command.NextWorkspace, modCommand("workspace.next", "{}"))
    assertEquals(Command.PreviousWorkspace, modCommand("workspace.previous", "{}"))
    assertEquals(Command.TogglePopup("containers"), modCommand("mod.popup.toggle", """{"id":"containers"}"""))
    assertNull(modCommand("mod.popup.toggle", "{}"))
  }

  @Test
  fun aModMayPutTextOnTheClipboard() {
    assertEquals(Command.WriteClipboard("https://github.com/o/r/pull/1"), modCommand("clipboard.write", """{"text":"https://github.com/o/r/pull/1"}"""))
    assertNull(modCommand("clipboard.write", """{"text":3}"""))
    assertNull(modCommand("clipboard.write", "{}"))
  }

  @Test
  fun anyOtherCommandIsRefused() {
    assertNull(modCommand("terminal.paste.confirm", "{}"))
    assertNull(modCommand("app.quit", "{}"))
    assertNull(modCommand("tab.close.confirm", "{}"))
    assertNull(modCommand("tab.close", "{}"))
    assertNull(modCommand("terminal.paste", "{}"))
    assertNull(modCommand("tab.select", """{"id":"x"}"""))
    assertNull(modCommand("tab.select", "not json"))
  }

  @Test
  fun listsTheShortcutsWithTheKeysTheUserSet() {
    val keys = keyMap(
      listOf(KeyBinding("cmd+k", "app.shortcuts.toggle"), KeyBinding(null, "tab.create"), KeyBinding("cmd+shift+c", "mod.popup.toggle", JsonObject(mapOf("id" to JsonPrimitive("containers"))))),
      listOf(PopupMod("containers", "Containers")),
    )
    val listed = modState(state, keys).keys
    assertEquals(ModKey("app.shortcuts.toggle", "Show shortcuts", "⌘K"), listed.single { it.command == "app.shortcuts.toggle" })
    assertEquals(ModKey("tab.create", "New tab", null), listed.single { it.command == "tab.create" })
    assertEquals(ModKey("mod.popup.toggle", "Open Containers", "⇧⌘C", id = "containers"), listed.single { it.command == "mod.popup.toggle" })
  }
}
