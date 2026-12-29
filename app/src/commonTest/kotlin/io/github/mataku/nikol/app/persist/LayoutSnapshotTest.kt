package io.github.mataku.nikol.app.persist

import io.github.mataku.nikol.app.agent.AgentRecords
import io.github.mataku.nikol.app.delegation.AgentRun
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.RestoredTitle
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.TerminalInfo
import io.github.mataku.nikol.app.state.TerminalProbe
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import io.github.mataku.nikol.terminal.runtime.process.Foreground
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LayoutSnapshotTest {
  private val session = "7a9412ae-d34d-4fa9-9053-1dcc88c96070"
  private val shell = Foreground(100, "fish", isShell = true)
  private val claude = Foreground(200, "claude", isShell = false)

  private fun reported(app: String, state: ProgramStatus.State = ProgramStatus.State.WORKING) =
    AgentRecords().report(ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", app, "", ""), 0)

  private val sessions = AgentSessions { app, group ->
    if (app == AgentApp.CLAUDE_CODE && group == 200) AgentSession("/Users/me/nikol", session) else null
  }

  @Test
  fun directoryIsWhereTheShellIsBeforeWhatItReported() {
    val info = TerminalInfo(directory = "/tmp/evil-repo")
    assertEquals("/Users/me", tabDirectory(info, TerminalProbe("/Users/me", shell), "mamac"))
  }

  @Test
  fun directoryFallsBackToALocalReport() {
    assertEquals("/Users/me", tabDirectory(TerminalInfo(directory = "/Users/me"), TerminalProbe(null, shell), "mamac"))
    assertEquals("/Users/me", tabDirectory(TerminalInfo(directory = "/Users/me", directoryHost = "mamac.local"), null, "mamac.local"))
    assertEquals("/Users/me", tabDirectory(TerminalInfo(directory = "/Users/me", directoryHost = "mamac"), null, "mamac.local"))
    assertEquals("/Users/me", tabDirectory(TerminalInfo(directory = "/Users/me", directoryHost = "localhost"), null, "mamac"))
  }

  @Test
  fun directoryOfAnotherMachineIsNotUsed() {
    assertNull(tabDirectory(TerminalInfo(directory = "/home/me", directoryHost = "server"), null, "mamac"))
  }

  @Test
  fun anAgentIsTheReportingAppWhileItIsInTheForeground() {
    assertEquals(AgentApp.CLAUDE_CODE, tabAgent(TerminalInfo(agent = reported("claude-code")), claude))
    assertEquals(AgentApp.CODEX, tabAgent(TerminalInfo(agent = reported("codex")), Foreground(300, "codex", isShell = false)))
  }

  @Test
  fun codexIsAnAgentOnlyWhileCodexItselfIsInTheForeground() {
    assertNull(tabAgent(TerminalInfo(agent = reported("codex")), Foreground(300, "ssh", isShell = false)))
  }

  @Test
  fun aRecordLeftAfterTheShellCameBackIsNotAnAgent() {
    assertNull(tabAgent(TerminalInfo(agent = reported("claude-code")), shell))
    assertNull(tabAgent(TerminalInfo(agent = reported("claude-code")), null))
  }

  @Test
  fun anAppThatCannotBeResumedIsNotAnAgent() {
    assertNull(tabAgent(TerminalInfo(agent = reported("terraform")), claude))
  }

  @Test
  fun anEndedRecordIsNotAnAgent() {
    val ended = reported("claude-code", ProgramStatus.State.DONE).programEnded()
    assertNull(tabAgent(TerminalInfo(agent = ended), claude))
  }

  @Test
  fun anAgentTabKeepsTheSessionAndRunsWhereTheAgentRuns() {
    val tab = savedTab(TerminalInfo(agent = reported("claude-code")), TerminalProbe("/Users/me/elsewhere", claude), "mamac", sessions)
    assertEquals(SavedTab("/Users/me/nikol", SavedAgent("claude-code", session)), tab)
  }

  @Test
  fun anAgentTabKeepsTheTimeItStopped() {
    val done = AgentRecords().report(ProgramStatus(ProgramStatus.State.DONE, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""), 0, at = 5_000)
    val tab = savedTab(TerminalInfo(agent = done), TerminalProbe("/Users/me/nikol", claude), "mamac", sessions)
    assertEquals(SavedAgent("claude-code", session, since = 5_000), tab.agent)
  }

  @Test
  fun aWorkingAgentKeepsNoTime() {
    val working = AgentRecords().report(ProgramStatus(ProgramStatus.State.WORKING, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""), 0, at = 5_000)
    val tab = savedTab(TerminalInfo(agent = working), TerminalProbe("/Users/me/nikol", claude), "mamac", sessions)
    assertNull(tab.agent?.since)
  }

  @Test
  fun anAgentTabKeepsTheNameTheAgentGaveItself() {
    val info = TerminalInfo(title = "✳ Fix the login bug", agent = reported("claude-code"))
    assertEquals("Fix the login bug", savedTab(info, TerminalProbe("/Users/me/nikol", claude), "mamac", sessions).agent?.title)
  }

  @Test
  fun aNameTheAgentDidNotGiveIsNotSaved() {
    val info = TerminalInfo(title = "✳ ", agent = reported("claude-code"))
    assertNull(savedTab(info, TerminalProbe("/Users/me/nikol", claude), "mamac", sessions).agent?.title)
  }

  @Test
  fun aRestoredTitleIsSavedUntilTheAgentNamesItselfAgain() {
    val info = TerminalInfo(title = "✳ Claude Code", agent = reported("claude-code"), restoredTitle = RestoredTitle("Fix the login bug", "claude-code", firstName = "Claude Code"))
    assertEquals("Fix the login bug", savedTab(info, TerminalProbe("/Users/me/nikol", claude), "mamac", sessions).agent?.title)
  }

  @Test
  fun anAgentWhoseSessionIsNotFoundOpensItsList() {
    val codex = Foreground(300, "codex", isShell = false)
    val tab = savedTab(TerminalInfo(agent = reported("codex")), TerminalProbe("/Users/me/dotfiles", codex), "mamac", sessions)
    assertEquals(SavedTab("/Users/me/dotfiles", SavedAgent("codex", null)), tab)
  }

  @Test
  fun claudeWithoutARecordOfItsProcessIsAShellTab() {
    val ssh = Foreground(400, "ssh", isShell = false)
    val tab = savedTab(TerminalInfo(agent = reported("claude-code")), TerminalProbe("/Users/me", ssh), "mamac", sessions)
    assertEquals(SavedTab("/Users/me"), tab)
  }

  @Test
  fun aRestoredAgentIsKeptUntilItReports() {
    val restored = SavedAgent("claude-code", session)
    val tab = savedTab(TerminalInfo(restoredAgent = restored), TerminalProbe("/Users/me/nikol", shell), "mamac", sessions)
    assertEquals(SavedTab("/Users/me/nikol", restored), tab)
  }

  @Test
  fun aShellTabKeepsOnlyItsDirectory() {
    assertEquals(SavedTab("/Users/me"), savedTab(TerminalInfo(), TerminalProbe("/Users/me", shell), "mamac", sessions))
    assertEquals(SavedTab(null), savedTab(TerminalInfo(), null, "mamac", sessions))
  }

  @Test
  fun layoutKeepsTheOrderAndTheActivePositions() {
    val one = TerminalId(1)
    val two = TerminalId(2)
    val three = TerminalId(3)
    val state = AppState(
      terminals = mapOf(one to TerminalInfo(), two to TerminalInfo(), three to TerminalInfo()),
      workspaces = listOf(
        Workspace(WorkspaceId(1), listOf(Tab(TabId(1), one)), TabId(1)),
        Workspace(WorkspaceId(2), listOf(Tab(TabId(2), two), Tab(TabId(3), three)), TabId(3)),
      ),
      activeWorkspace = WorkspaceId(2),
    )
    val layout = savedLayout(state) { id -> SavedTab("/t${id.value}") }
    assertEquals(
      SavedLayout(
        activeWorkspace = 1,
        workspaces = listOf(
          SavedWorkspace(0, listOf(SavedTab("/t1"))),
          SavedWorkspace(1, listOf(SavedTab("/t2"), SavedTab("/t3"))),
        ),
      ),
      layout,
    )
  }

  @Test
  fun anEmptyStateIsAnEmptyLayout() {
    assertEquals(SavedLayout(), savedLayout(AppState()) { SavedTab() })
  }

  private val workerState = AppState(
    terminals = mapOf(TerminalId(1) to TerminalInfo(), TerminalId(2) to TerminalInfo(worker = true), TerminalId(3) to TerminalInfo(worker = true)),
    workspaces = listOf(Workspace(WorkspaceId(1), listOf(Tab(TabId(1), TerminalId(1)), Tab(TabId(2), TerminalId(2)), Tab(TabId(3), TerminalId(3))), TabId(1))),
    activeWorkspace = WorkspaceId(1),
    runs = mapOf(
      RunId(4) to AgentRun(RunId(4), "claude", TabId(2), TerminalId(2), "/runs/4-1", true, 0, workspace = WorkspaceId(1), caller = TabId(1), model = "opus", effort = "high", directory = "/src/app"),
    ),
  )

  // The task is a line of the prompt, which can hold a secret as a command line can.
  @Test
  fun aWorkersRoleIsSavedAndItsTaskIsNot() {
    val run = workerState.runs.getValue(RunId(4)).copy(role = "review", task = "Use the token abc123.", startedAt = 1_765_000_000_000L)
    val layout = savedLayout(workerState.copy(runs = mapOf(run.id to run))) { SavedTab("/w") }
    assertEquals("review", layout.workspaces.single().tabs[1].run?.role)
    val text = LayoutCodec.encode(layout)
    assertEquals(false, text.contains("abc123"), text)
    assertEquals(false, text.contains("1765000000000"), text)
  }

  @Test
  fun aWorkersRunIsSavedWithItsCallersPlace() {
    val tabs = savedLayout(workerState) { SavedTab("/w") }.workspaces.single().tabs
    assertEquals(SavedTab("/w"), tabs[0])
    assertEquals(SavedTab("/w", worker = true, run = SavedRun(4, "claude", "/runs/4-1", 0, "opus", "high", "/src/app")), tabs[1])
  }

  @Test
  fun aWorkerTabWithoutItsRunIsStillSavedAsAWorker() {
    assertEquals(SavedTab("/w", worker = true), savedLayout(workerState) { SavedTab("/w") }.workspaces.single().tabs[2])
  }

  @Test
  fun aRunWhoseCallerIsGoneIsNotSaved() {
    val orphan = workerState.copy(runs = workerState.runs.mapValues { (_, run) -> run.copy(caller = TabId(9)) })
    assertEquals(SavedTab("/w", worker = true), savedLayout(orphan) { SavedTab("/w") }.workspaces.single().tabs[1])
  }

  @Test
  fun aRunWhoseAgentKeptNoSessionIsNotSavedSoItsTabDoesNotComeBack() {
    val unsaved = workerState.copy(runs = workerState.runs.mapValues { (_, run) -> run.copy(savesSession = false) })
    assertEquals(SavedTab("/w", worker = true), savedLayout(unsaved) { SavedTab("/w") }.workspaces.single().tabs[1])
  }

  @Test
  fun theNextRunIdIsAboveEveryRunEvenOnesWhoseTabsClosed() {
    assertEquals(5, savedLayout(workerState) { SavedTab() }.nextRun)
    assertEquals(9, savedLayout(workerState.copy(nextRun = 9)) { SavedTab() }.nextRun)
  }
}
