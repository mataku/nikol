package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.persist.SavedLayout
import io.github.mataku.nikol.app.persist.SavedNode
import io.github.mataku.nikol.app.persist.SavedSplit
import io.github.mataku.nikol.app.persist.SavedTab
import io.github.mataku.nikol.app.persist.SavedWorkspace
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.app.state.SplitNode.Branch
import io.github.mataku.nikol.app.state.SplitNode.Leaf
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppStoreSplitTest {
  private val host = FakeHost()
  private val posted = ArrayList<() -> Unit>()
  private val store = AppStore(host, FakeClipboard()) { posted += it }
  private val state get() = store.state.value
  private val workspace get() = state.currentWorkspace!!
  private val roomy = GridSize(120, 40)

  private fun send(id: TerminalId, event: TerminalEvent) {
    host.listeners.getValue(id)(event)
    posted.toList().also { posted.clear() }.forEach { it() }
  }

  private fun create(): TerminalId {
    store.run(Command.CreateWorkspace())
    return state.active!!
  }

  private fun splitRight(): TerminalId {
    store.run(Command.SplitPane(Axis.HORIZONTAL, roomy))
    return state.active!!
  }

  private fun splitDown(): TerminalId {
    store.run(Command.SplitPane(Axis.VERTICAL, roomy))
    return state.active!!
  }

  private fun tabOf(terminal: TerminalId) = state.workspaces.flatMap { it.tabs }.single { it.terminal == terminal }.id

  private fun working(app: String = "claude-code") =
    TerminalEvent.StatusReported(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", app, "", ""))

  @Test
  fun aSplitWithoutASizeTakesTheFocusedTerminalsSize() {
    val left = create()
    host.sizes[left] = roomy
    store.run(Command.SplitPane(Axis.HORIZONTAL, null))
    assertEquals(GridSize(60, 40), host.created[state.active!!])
  }

  @Test
  fun aSplitWithoutASizeDoesNothingWhileTheTerminalHasNone() {
    create()
    store.run(Command.SplitPane(Axis.VERTICAL, null))
    assertEquals(1, workspace.tabs.size)
  }

  @Test
  fun splittingOpensAPaneRightOfTheFocusedOneAndFocusesIt() {
    val left = create()
    host.probes[left] = TerminalProbe("/src/app", null)
    val right = splitRight()
    assertEquals(listOf(left, right), workspace.tabs.map { it.terminal })
    assertEquals(Branch(Axis.HORIZONTAL, 0.5f, Leaf(tabOf(left)), Leaf(tabOf(right))), workspace.splits.single().root)
    assertEquals(tabOf(right), workspace.activeTab)
    assertEquals("/src/app", host.directories[right])
  }

  @Test
  fun aSplitWithoutRoomForTheMinimumDoesNothing() {
    create()
    store.run(Command.SplitPane(Axis.HORIZONTAL, GridSize(39, 40)))
    store.run(Command.SplitPane(Axis.VERTICAL, GridSize(120, 9)))
    assertEquals(1, workspace.tabs.size)
    assertTrue(workspace.splits.isEmpty())
  }

  @Test
  fun splittingAPaneOfASplitTabGrowsItsTree() {
    val left = create()
    val right = splitRight()
    val below = splitDown()
    val split = workspace.splits.single()
    assertEquals(
      Branch(Axis.HORIZONTAL, 0.5f, Leaf(tabOf(left)), Branch(Axis.VERTICAL, 0.5f, Leaf(tabOf(right)), Leaf(tabOf(below)))),
      split.root,
    )
    assertEquals(tabOf(below), split.focused)
  }

  @Test
  fun theTabBarShowsASplitTabOnceAtItsPlace() {
    create()
    val right = splitRight()
    store.run(Command.CreateTab())
    val other = state.active!!
    assertEquals(listOf(listOf(workspace.tabs[0].id, tabOf(right)), listOf(tabOf(other))), state.barItems(workspace).map { it.panes })
  }

  @Test
  fun aNewTabFromAPaneOpensAfterTheWholeSplitTab() {
    val left = create()
    splitRight()
    store.run(Command.SelectTab(tabOf(left)))
    store.run(Command.CreateTab())
    assertEquals(state.active, workspace.tabs.last().terminal)
  }

  @Test
  fun focusMovesByDirectionAndStaysAtTheEdge() {
    val left = create()
    val right = splitRight()
    store.run(Command.FocusPane(Direction.LEFT))
    assertEquals(left, state.active)
    store.run(Command.FocusPane(Direction.LEFT))
    assertEquals(left, state.active)
    store.run(Command.FocusPane(Direction.RIGHT))
    assertEquals(right, state.active)
  }

  @Test
  fun nextAndPreviousPaneGoAroundTheTab() {
    val left = create()
    val right = splitRight()
    store.run(Command.NextPane)
    assertEquals(left, state.active)
    store.run(Command.PreviousPane)
    assertEquals(right, state.active)
  }

  @Test
  fun nextTabSkipsOverTheOtherPanesOfASplitTab() {
    val left = create()
    splitRight()
    store.run(Command.CreateTab())
    val other = state.active!!
    store.run(Command.SelectTab(tabOf(left)))
    store.run(Command.NextTab)
    assertEquals(other, state.active)
    store.run(Command.NextTab)
    assertEquals(left, state.active, "coming back to a split tab focuses the pane it had")
  }

  @Test
  fun selectingAPaneFocusesItInItsTab() {
    val left = create()
    val right = splitRight()
    store.run(Command.CreateTab())
    store.run(Command.SelectTab(tabOf(left)))
    assertEquals(left, state.active)
    assertEquals(tabOf(left), workspace.splits.single().focused)
    store.run(Command.SelectTab(tabOf(right)))
    assertEquals(right, state.active)
  }

  @Test
  fun aPaneExitingLiftsItsSiblingAndFocusesTheNeighbor() {
    val left = create()
    val right = splitRight()
    val below = splitDown()
    send(below, TerminalEvent.Exited(0))
    assertEquals(Branch(Axis.HORIZONTAL, 0.5f, Leaf(tabOf(left)), Leaf(tabOf(right))), workspace.splits.single().root)
    assertEquals(right, state.active)
    send(right, TerminalEvent.Exited(0))
    assertTrue(workspace.splits.isEmpty())
    assertEquals(left, state.active)
  }

  @Test
  fun closeTabClosesOnlyTheFocusedPane() {
    val left = create()
    val right = splitRight()
    store.run(Command.CloseTab())
    assertEquals(listOf(right), host.closed)
    assertEquals(listOf(left), workspace.tabs.map { it.terminal })
  }

  @Test
  fun closingTheWholeTabClosesEveryPaneAndKeepsOtherTabs() {
    val left = create()
    val right = splitRight()
    store.run(Command.CreateTab())
    val other = state.active!!
    store.run(Command.SelectTab(tabOf(left)))
    store.run(Command.CloseTabGroup())
    assertEquals(setOf(left, right), host.closed.toSet())
    assertEquals(listOf(other), workspace.tabs.map { it.terminal })
  }

  @Test
  fun closingTheWholeTabAsksWhenAnyPaneRunsAnAgent() {
    val left = create()
    val right = splitRight()
    send(left, working())
    store.run(Command.CloseTabGroup())
    assertEquals(PendingClose(tabOf(left), wholeTab = true), state.overlays.pendingClose)
    assertTrue(host.closed.isEmpty())
    store.run(Command.ConfirmCloseTab)
    assertEquals(setOf(left, right), host.closed.toSet())
  }

  @Test
  fun closingTheWholeTabCountsTheAgentsAndWorkersOfEveryPane() {
    val left = create()
    val right = splitRight()
    send(left, working())
    send(right, working())
    store.run(Command.StartRun(RunId(1), left, "codex", reportsStatus = true, folder = "/runs/1", directory = "/src", script = "/start/1.sh"))
    store.run(Command.StartRun(RunId(2), right, "codex", reportsStatus = true, folder = "/runs/2", directory = "/src", script = "/start/2.sh"))
    store.run(Command.CloseTabGroup())
    val pending = state.overlays.pendingClose!!
    assertEquals(ClosingAgents(2, 2), state.closingAgents(pending.tab, pending.wholeTab))
    assertEquals(ClosingAgents(1, 1), state.closingAgents(tabOf(right), wholeTab = false))
  }

  @Test
  fun theConfirmationNamesWhatClosesWithThePaneOrTheWholeTab() {
    val left = create()
    val right = splitRight()
    send(left, working())
    store.run(Command.CloseTabGroup())
    val whole = state.closeAsk(state.overlays.pendingClose!!)!!
    assertEquals(CloseAsk(tabOf(left), "Tab 1", workers = 0, pane = false, otherPanes = 1, agentPanes = 1), whole)
    assertEquals(CloseAsk(tabOf(right), "Tab 2", workers = 0, pane = true, otherPanes = 0, agentPanes = 0), state.closeAsk(PendingClose(tabOf(right))))
  }

  @Test
  fun resizingAndEqualizingChangeTheRatios() {
    val left = create()
    splitRight()
    store.run(Command.ResizeSplit(tabOf(left), emptyList(), 0.3f))
    assertEquals(0.3f, (workspace.splits.single().root as Branch).ratio)
    store.run(Command.EqualizePanes)
    assertEquals(0.5f, (workspace.splits.single().root as Branch).ratio)
  }

  @Test
  fun everyVisiblePaneIsShownAndMarkedRead() {
    val left = create()
    val right = splitRight()
    send(left, working())
    send(left, TerminalEvent.StatusReported(ProgramStatus(ProgramStatus.State.IDLE, ProgramStatus.Kind.NONE, null, "", "claude-code", "", "")))
    assertTrue(state.isShown(tabOf(left)))
    assertTrue(state.isShown(tabOf(right)))
    assertEquals(false, state.terminals.getValue(left).agent.hasUnread)
  }

  @Test
  fun aWorkerBelongsToThePaneWhoseAgentStartedIt() {
    val left = create()
    val right = splitRight()
    store.run(Command.StartRun(RunId(1), left, "codex", reportsStatus = true, folder = "/runs/1", directory = "/src", script = "/start/1.sh"))
    val worker = state.runs.getValue(RunId(1))
    assertEquals(listOf(worker.tab), state.workersOf(tabOf(left)).map { it.id })
    assertTrue(state.workersOf(tabOf(right)).isEmpty())
    assertTrue(workspace.splits.single().root.leaves.none { it == worker.tab }, "a worker is not a pane")
    store.run(Command.SelectTab(tabOf(right)))
    store.run(Command.CloseTab())
    assertNull(state.workspaces.flatMap { it.tabs }.firstOrNull { it.terminal == right })
    assertTrue(worker.tab in state.workerTabs, "the left pane's worker stays")
  }

  @Test
  fun movingFocusHidesAShownWorker() {
    val left = create()
    splitRight()
    store.run(Command.SelectTab(tabOf(left)))
    store.run(Command.StartRun(RunId(1), left, "codex", reportsStatus = true, folder = "/runs/1", directory = "/src", script = "/start/1.sh"))
    store.run(Command.SelectTab(state.runs.getValue(RunId(1)).tab))
    assertTrue(state.shownWorker != null)
    store.run(Command.FocusPane(Direction.RIGHT))
    assertNull(state.shownWorker)
  }

  @Test
  fun aSavedSplitComesBackWithItsFocus() {
    val tree = SavedNode(axis = "horizontal", ratio = 0.3f, first = SavedNode(tab = 0), second = SavedNode(tab = 1))
    store.run(Command.RestoreWorkspaces(SavedLayout(workspaces = listOf(SavedWorkspace(1, listOf(SavedTab(), SavedTab()), splits = listOf(SavedSplit(1, tree)))))))
    val tabs = workspace.tabs.map { it.id }
    assertEquals(Split(Branch(Axis.HORIZONTAL, 0.3f, Leaf(tabs[0]), Leaf(tabs[1])), tabs[1]), workspace.splits.single())
    assertEquals(tabs[1], workspace.activeTab)
  }
}
