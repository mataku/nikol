package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.persist.SavedLayout
import io.github.mataku.nikol.app.persist.SavedTab
import io.github.mataku.nikol.app.persist.SavedWorkspace
import io.github.mataku.nikol.settings.core.LoadedSettings
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.settings.core.WorkspaceOrder
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class AppStoreWorkspaceOrderTest {
  private val host = FakeHost()
  private val clipboard = FakeClipboard()
  private val saver = FakeLayoutSaver()
  private val savedSettings = ArrayList<Settings>()
  private var store = storeWith(WorkspaceOrder.RECENT)
  private val state get() = store.state.value

  private fun storeWith(order: WorkspaceOrder) =
    AppStore(host, clipboard, LoadedSettings(Settings(workspaceOrder = order), SettingsLoad.OK), { savedSettings += it }, saver) { it() }

  private fun create(): TerminalId {
    store.run(Command.CreateWorkspace())
    return state.active!!
  }

  private fun shown() = state.orderedWorkspaces().map { it.activeTerminal }

  private fun idOf(terminal: TerminalId) = state.workspaces.single { it.activeTerminal == terminal }.id

  private fun report(terminal: TerminalId, reported: State, id: String = "") =
    host.listeners.getValue(terminal)(TerminalEvent.StatusReported(ProgramStatus(reported, ProgramStatus.Kind.NONE, null, id, "claude-code", "", "")))

  @Test
  fun anAgentThatStopsWorkingBringsItsWorkspaceToTheTop() {
    for (stopped in listOf(State.DONE, State.ERROR, State.BLOCKED)) {
      store = storeWith(WorkspaceOrder.RECENT)
      val first = create()
      val second = create()
      report(first, State.WORKING)
      assertEquals(listOf(second, first), shown(), "working, before $stopped")
      report(first, stopped)
      assertEquals(listOf(first, second), shown(), "$stopped")
    }
  }

  @Test
  fun anAgentThatStopsAgainWithoutTheUserTypingThereMovesNothing() {
    val first = create()
    val second = create()
    report(first, State.WORKING)
    report(first, State.DONE)
    store.run(Command.TerminalTyped(second))
    report(first, State.WORKING)
    report(first, State.DONE)
    assertEquals(listOf(second, first), shown())
    store.run(Command.TerminalTyped(first))
    store.run(Command.TerminalTyped(second))
    report(first, State.WORKING)
    report(first, State.BLOCKED)
    assertEquals(listOf(first, second), shown())
  }

  @Test
  fun anAgentThatWasNotWorkingOrOnlyGoesIdleMovesNothing() {
    val first = create()
    val second = create()
    report(first, State.DONE)
    report(first, State.WORKING)
    report(first, State.IDLE)
    report(first, State.WORKING)
    report(first, State.CLEAR)
    assertEquals(listOf(second, first), shown())
  }

  @Test
  fun aSubagentThatStopsUnderAWorkingAgentMovesNothing() {
    val first = create()
    val second = create()
    report(first, State.WORKING)
    report(first, State.WORKING, "task")
    report(first, State.DONE, "task")
    assertEquals(listOf(second, first), shown())
  }

  @Test
  fun aWorkerThatStopsMovesNothing() {
    val caller = create()
    val second = create()
    store.run(Command.StartRun(RunId(1), caller, "codex", reportsStatus = true, folder = "/runs/1-100", directory = "/src/app", script = "/start/1.sh"))
    val worker = state.runs.getValue(RunId(1)).terminal
    report(worker, State.WORKING)
    report(worker, State.DONE)
    assertEquals(listOf(second, caller), shown())
  }

  @Test
  fun whatAnAgentDidBeforeNikolShowedItAgainMovesNothing() {
    val first = create()
    val second = create()
    val working = PastEvent.Status(2_000, ProgramStatus(State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""))
    host.listeners.getValue(first)(TerminalEvent.Replayed(listOf(working, working.copy(ageMillis = 1_000, status = working.status.copy(state = State.DONE)))))
    assertEquals(listOf(second, first), shown())
  }

  @Test
  fun aNewWorkspaceGoesToTheTop() {
    val first = create()
    val second = create()
    assertEquals(listOf(second, first), shown())
  }

  @Test
  fun aWorkspaceALensMakesOnItsOwnGoesLastUntilTheUserTypesInIt() {
    val first = create()
    val second = create()
    store.run(Command.CreateWorkspace(byUser = false))
    val made = state.active!!
    assertEquals(listOf(second, first, made), shown())
    store.run(Command.TerminalTyped(made))
    assertEquals(listOf(made, second, first), shown())
  }

  @Test
  fun openingAWorkspaceDoesNotMoveItButTypingInItDoes() {
    val first = create()
    val second = create()
    store.run(Command.SelectWorkspace(idOf(first)))
    assertEquals(listOf(second, first), shown())
    store.run(Command.TerminalTyped(first))
    assertEquals(listOf(first, second), shown())
  }

  @Test
  fun typingOnInTheTopWorkspaceKeepsTheStateAndSavesNothing() {
    val first = create()
    val before = state
    val changes = saver.changes
    store.run(Command.TerminalTyped(first))
    assertSame(before, state)
    assertEquals(changes, saver.changes)
  }

  @Test
  fun aPasteCountsOnceItReachesTheTerminal() {
    val first = create()
    val second = create()
    store.run(Command.SelectWorkspace(idOf(first)))
    clipboard.text = "ls\nrm"
    host.unsafe = true
    store.run(Command.Paste)
    assertEquals(listOf(second, first), shown())
    store.run(Command.ConfirmPaste)
    assertEquals(listOf(first, second), shown())
  }

  @Test
  fun theKeysFollowTheOrderShown() {
    val first = create()
    val second = create()
    val third = create()
    store.run(Command.TerminalTyped(first))
    assertEquals(listOf(first, third, second), shown())
    store.run(Command.SelectWorkspaceAt(1))
    assertEquals(third, state.active)
    store.run(Command.NextWorkspace)
    assertEquals(second, state.active)
    store.run(Command.NextWorkspace)
    assertEquals(first, state.active)
  }

  @Test
  fun aWorkspaceIsMovedByHandOnlyInTheManualOrder() {
    val first = create()
    create()
    val before = state.workspaces
    store.run(Command.MoveWorkspace(idOf(first), null))
    assertEquals(before, state.workspaces)
    store.run(Command.SetWorkspaceOrder(WorkspaceOrder.MANUAL))
    store.run(Command.MoveWorkspace(idOf(first), null))
    assertEquals(before.reversed(), state.workspaces)
  }

  @Test
  fun choosingTheRecentOrderUsesWhatWasTypedBefore() {
    store = storeWith(WorkspaceOrder.MANUAL)
    val first = create()
    val second = create()
    store.run(Command.TerminalTyped(first))
    store.run(Command.TerminalTyped(second))
    assertEquals(listOf(first, second), shown())
    store.run(Command.SetWorkspaceOrder(WorkspaceOrder.RECENT))
    assertEquals(listOf(second, first), shown())
    assertEquals(WorkspaceOrder.RECENT, savedSettings.last().workspaceOrder)
  }

  @Test
  fun theOrderComesBackAfterARestart() {
    val saved = SavedLayout(workspaces = listOf(1, 3, 2).map { rank -> SavedWorkspace(0, listOf(SavedTab("/$rank")), updateRank = rank) })
    store.run(Command.RestoreWorkspaces(saved, null))
    assertEquals(listOf("/3", "/2", "/1"), shown().map { host.directories[it] })
    assertEquals(saved.workspaces.map { it.updateRank }, store.snapshot()!!.workspaces.map { it.updateRank })
  }

  private fun tabsByRank() = state.currentWorkspace!!.tabs.sortedByDescending { it.updateRank }.map { it.terminal }

  @Test
  fun aNewTabOrPaneIsTheOneUpdatedLastAndTheTabBarKeepsItsOrder() {
    val first = create()
    store.run(Command.CreateTab())
    val second = state.active!!
    store.run(Command.TerminalTyped(first))
    assertEquals(listOf(first, second), tabsByRank())
    store.run(Command.SplitPane(Axis.HORIZONTAL, GridSize(200, 50)))
    val pane = state.active!!
    assertEquals(listOf(pane, first, second), tabsByRank())
    store.run(Command.TerminalTyped(first))
    val bar = state.currentWorkspace!!.tabs
    store.run(Command.TerminalTyped(second))
    assertEquals(bar.map { it.id }, state.currentWorkspace!!.tabs.map { it.id })
    assertEquals(listOf(second, first, pane), tabsByRank())
  }

  @Test
  fun theOrderOfTheTabsComesBackAfterARestart() {
    val saved = SavedLayout(workspaces = listOf(SavedWorkspace(0, listOf(1, 3, 2).map { SavedTab("/$it", updateRank = it) })))
    store.run(Command.RestoreWorkspaces(saved, null))
    assertEquals(listOf("/3", "/2", "/1"), tabsByRank().map { host.directories[it] })
    assertEquals(listOf(1, 3, 2), store.snapshot()!!.workspaces.single().tabs.map { it.updateRank })
  }
}
