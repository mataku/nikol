package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.settings.core.notice.NoticeKind
import io.github.mataku.nikol.app.delegation.AgentRun
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class WorkspacesTest {
  private val all = listOf(1, 2, 3)

  @Test
  fun steppingWrapsAroundAtTheEnds() {
    assertEquals(2, stepped(all, 1, 1))
    assertEquals(1, stepped(all, 3, 1))
    assertEquals(3, stepped(all, 1, -1))
  }

  @Test
  fun steppingWithoutItemsGoesNowhere() {
    assertNull(stepped(emptyList<Int>(), null, 1))
  }

  @Test
  fun removingTheActiveItemActivatesTheNextOneOrElseThePrevious() {
    assertEquals(3, activeAfterRemoving(all, 2, 2))
    assertEquals(2, activeAfterRemoving(all, 3, 3))
    assertNull(activeAfterRemoving(listOf(1), 1, 1))
  }

  @Test
  fun removingAHiddenItemKeepsTheActiveOne() {
    assertEquals(1, activeAfterRemoving(all, 1, 3))
  }

  private fun tab(n: Int) = Tab(TabId(n), TerminalId(n))

  private val workspace = Workspace(WorkspaceId(1), listOf(tab(1), tab(2), tab(3)), TabId(2))

  @Test
  fun aNewTabGoesRightOfTheActiveOneAndBecomesActive() {
    val next = workspace.withTab(tab(4))
    assertEquals(listOf(1, 2, 4, 3), next.tabs.map { it.id.value })
    assertEquals(TabId(4), next.activeTab)
  }

  @Test
  fun removingTheActiveTabActivatesTheNextOneOrElseThePrevious() {
    assertEquals(TabId(3), workspace.withoutTab(TabId(2))!!.activeTab)
    assertEquals(TabId(2), workspace.copy(activeTab = TabId(3)).withoutTab(TabId(3))!!.activeTab)
  }

  @Test
  fun removingAHiddenTabKeepsTheActiveOne() {
    val next = workspace.withoutTab(TabId(1))!!
    assertEquals(listOf(2, 3), next.tabs.map { it.id.value })
    assertEquals(TabId(2), next.activeTab)
  }

  @Test
  fun removingTheLastTabLeavesNoWorkspace() {
    assertNull(Workspace(WorkspaceId(1), listOf(tab(1)), TabId(1)).withoutTab(TabId(1)))
  }

  @Test
  fun removingAnUnknownTabChangesNothing() {
    assertEquals(workspace, workspace.withoutTab(TabId(9)))
  }

  @Test
  fun aWorkspaceAlwaysHasItsActiveTab() {
    assertFailsWith<IllegalArgumentException> { Workspace(WorkspaceId(1), emptyList(), TabId(1)) }
    assertFailsWith<IllegalArgumentException> { Workspace(WorkspaceId(1), listOf(tab(1)), TabId(2)) }
  }

  @Test
  fun theActiveTerminalIsTheActiveTabs() {
    assertEquals(TerminalId(2), workspace.activeTerminal)
  }

  // Workspace 1 holds tabs 1 and 2, workspace 2 holds tab 3, and each tab has the terminal of its number.
  private val state = AppState(
    terminals = (1..3).associate { TerminalId(it) to TerminalInfo() },
    workspaces = listOf(
      Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1)), Tab(TabId(2), TerminalId(2))), TabId(1)),
      Workspace(WorkspaceId(2), listOf(Tab(TabId(3), TerminalId(3))), TabId(3)),
    ),
    activeWorkspace = WorkspaceId(1),
  )

  private fun notice(tab: Int) = Notice(NoticeId(tab), NoticeKind.entries.first(), TabId(tab), "agent", "app")

  @Test
  fun removingATabTakesWhatBelongsToItAndKeepsTheRest() {
    val before = state.copy(notices = listOf(notice(1), notice(3)), shownWorker = TabId(1)).withOverlays { it.copy(pendingClose = PendingClose(TabId(1))) }
    val after = before.withoutTab(TabId(1))
    assertEquals(listOf(TabId(2)), after.workspaces.first().tabs.map { it.id })
    assertEquals(TabId(2), after.workspaces.first().activeTab)
    assertNull(after.overlays.pendingClose)
    assertNull(after.shownWorker)
    assertEquals(listOf(TabId(3)), after.notices.map { it.tab })
  }

  @Test
  fun theActiveTabAfterARemovalSkipsAWorkerShownOverItsCaller() {
    val run = AgentRun(RunId(1), "claude", TabId(4), TerminalId(4), "/runs/1", reportsStatus = true, phaseSince = 0, workspace = WorkspaceId(1), caller = TabId(1))
    val tabs = listOf(Tab(TabId(1), TerminalId(1)), Tab(TabId(4), TerminalId(4)), Tab(TabId(2), TerminalId(2)))
    val withWorker = state.copy(
      terminals = state.terminals + (TerminalId(4) to TerminalInfo()),
      workspaces = listOf(state.workspaces[0].copy(tabs = tabs), state.workspaces[1]),
      runs = mapOf(run.id to run),
    )
    assertEquals(TabId(2), withWorker.withoutTab(TabId(1)).workspaces.first().activeTab)
  }

  @Test
  fun removingTheLastTabRemovesItsWorkspace() {
    val after = state.withOverlays { it.copy(pendingClose = PendingClose(TabId(3))) }.copy(activeWorkspace = WorkspaceId(2)).withoutTab(TabId(3))
    assertEquals(listOf(WorkspaceId(1)), after.workspaces.map { it.id })
    assertEquals(WorkspaceId(1), after.activeWorkspace)
    assertNull(after.overlays.pendingClose)
  }

  @Test
  fun removingAWorkspaceKeepsAConfirmationForAnotherOne() {
    val after = state.withOverlays { it.copy(pendingClose = PendingClose(TabId(3))) }.copy(notices = listOf(notice(1), notice(3))).withoutWorkspace(state.workspaces[0])
    assertEquals(PendingClose(TabId(3)), after.overlays.pendingClose)
    assertEquals(listOf(TabId(3)), after.notices.map { it.tab })
    assertEquals(WorkspaceId(2), after.activeWorkspace)
  }

  @Test
  fun anExitTakesTheTerminalItsTabAndOnlyItsOwnPaste() {
    val waiting = state.withOverlays { it.copy(pendingPaste = PendingPaste(TerminalId(2), "rm -rf ~\n")) }
    val other = waiting.afterExit(TerminalId(1))
    assertEquals(PendingPaste(TerminalId(2), "rm -rf ~\n"), other.overlays.pendingPaste)
    assertTrue(TerminalId(1) !in other.terminals)
    assertEquals(listOf(TabId(2)), other.workspaces.first().tabs.map { it.id })
    assertNull(waiting.afterExit(TerminalId(2)).overlays.pendingPaste)
  }

  @Test
  fun anExitOfAnUnknownTerminalChangesNothing() {
    assertSame(state, state.afterExit(TerminalId(9)))
  }

  private fun idleState(lastReports: List<Long?>, working: Set<Int> = emptySet()): AppState {
    val caller = Tab(TabId(1), TerminalId(1))
    val workers = lastReports.indices.map { Tab(TabId(10 + it), TerminalId(10 + it)) }
    val runs = lastReports.mapIndexed { index, at ->
      val state = if (index in working) ProgramStatus.State.WORKING else ProgramStatus.State.DONE
      AgentRun(RunId(index + 1), "claude", workers[index].id, workers[index].terminal, "/runs/$index", true, phaseSince = 0, lastState = state, lastReportAt = at, caller = caller.id)
    }
    return AppState(
      terminals = (listOf(caller) + workers).associate { it.terminal to TerminalInfo() },
      workspaces = listOf(Workspace(WorkspaceId(1), listOf(caller) + workers, caller.id)),
      activeWorkspace = WorkspaceId(1),
      runs = runs.associateBy { it.id },
    )
  }

  @Test
  fun idleWorkersOverTheLimitAreTheOnesThatLastWorkedLongestAgo() {
    val state = idleState(listOf(500, 100, 400, 300))
    assertEquals(listOf(RunId(2), RunId(4)), state.idleWorkersOverLimit(TabId(1), limit = 2).sorted())
  }

  @Test
  fun workersThatStillWorkNeitherCountNorGo() {
    val state = idleState(listOf(100, 200, 300), working = setOf(0))
    assertEquals(emptyList(), state.idleWorkersOverLimit(TabId(1), limit = 2))
  }

  @Test
  fun noLimitClosesNothing() {
    assertEquals(emptyList(), idleState(listOf(1, 2, 3)).idleWorkersOverLimit(TabId(1), limit = null))
  }

  private fun List<RunId>.sorted() = sortedBy { it.value }
}
