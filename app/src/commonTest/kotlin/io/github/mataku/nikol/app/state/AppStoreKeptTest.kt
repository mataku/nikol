package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.settings.core.notice.NoticeKind
import io.github.mataku.nikol.app.persist.SavedAgent
import io.github.mataku.nikol.app.persist.SavedLayout
import io.github.mataku.nikol.app.persist.SavedRun
import io.github.mataku.nikol.app.persist.SavedTab
import io.github.mataku.nikol.app.persist.SavedWorkspace
import io.github.mataku.nikol.app.delegation.ResumeScripts
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.settings.core.LoadedSettings
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.settings.core.WorkerSettings
import io.github.mataku.nikol.terminal.runtime.process.Foreground
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.terminal.runtime.ProgramStatus.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppStoreKeptTest {
  private val session = "7a9412ae-d34d-4fa9-9053-1dcc88c96070"
  private val a = "a".repeat(32)
  private val b = "b".repeat(32)
  private val c = "c".repeat(32)
  private val host = FakeHost()
  private val saver = FakeLayoutSaver()
  private val sounds = FakeSounds()
  private val posted = ArrayList<() -> Unit>()
  private var runFolders = setOf("/runs/4-1")
  private val scripts = object : ResumeScripts {
    override fun isRunFolder(folder: String) = folder in runFolders

    override fun write(run: Int, script: String): String = "/nikol/resume/$run.sh"
  }

  private fun store(settings: Settings = Settings()) =
    AppStore(host, FakeClipboard(), LoadedSettings(settings, SettingsLoad.OK), {}, saver, sounds = sounds, resumeScripts = scripts) { posted += it }

  private var store = store()
  private val state get() = store.state.value

  private fun flush() = posted.toList().also { posted.clear() }.forEach { it() }

  private fun restore(vararg tabs: SavedTab) {
    store.run(Command.RestoreWorkspaces(SavedLayout(workspaces = listOf(SavedWorkspace(0, tabs.toList()))), null))
    flush()
  }

  private val agent = SavedAgent("claude-code", session)
  private val run = SavedRun(4, "claude", "/runs/4-1", 0, directory = "/src/app")

  private fun terminals() = state.workspaces.single().tabs.map { it.terminal }

  private fun status(age: Long, state: State) = PastEvent.Status(age, ProgramStatus(state, ProgramStatus.Kind.NONE, null, "", "claude-code", "", ""))

  private fun replay(id: TerminalId, vararg events: PastEvent) {
    host.listeners.getValue(id)(TerminalEvent.Replayed(events.toList()))
    flush()
  }

  @Test
  fun aTabWhoseProgramKeptRunningConnectsAgainAndTypesNothing() {
    host.kept = KeptTerminals(setOf(a), emptyMap())
    restore(SavedTab("/src/app", agent, live = a), SavedTab("/src/app", agent))
    val (kept, restored) = terminals()
    assertEquals(a, host.lives[kept])
    assertEquals(setOf(a), host.prepared)
    assertEquals(null, host.inputs[kept])
    assertEquals(null, host.lives[restored])
    assertEquals("claude --resume $session\r", host.inputs[restored])
  }

  @Test
  fun tabsComeBackOnlyOnceTheirKeptTerminalsHaveConnected() {
    host.kept = KeptTerminals(setOf(a), emptyMap())
    host.holdPrepared = true
    restore(SavedTab("/src/app", agent, live = a), SavedTab("/src/app", agent))
    assertTrue(state.workspaces.isEmpty())
    assertTrue(host.created.isEmpty())
    host.finishPrepared()
    flush()
    assertEquals(listOf(a, null), terminals().map { host.lives[it] })
  }

  @Test
  fun nothingIsSavedWhileTheKeptTerminalsConnect() {
    host.kept = KeptTerminals(setOf(a), emptyMap())
    host.holdPrepared = true
    restore(SavedTab(live = a))
    store.run(Command.CreateTab())
    store.run(Command.NextWorkspace)
    assertEquals(0, saver.changes)
    assertTrue(state.workspaces.isEmpty())
  }

  // A workspace made meanwhile would open the socket for nikol agent before the restored runs and their ids are back, and be saved alone over the layout.
  @Test
  fun aWorkspaceAskedForWhileTheKeptTerminalsConnectOpensAfterTheRestoredOnes() {
    host.kept = KeptTerminals(setOf(a), emptyMap())
    host.holdPrepared = true
    restore(SavedTab(live = a))
    store.run(Command.CreateWorkspace())
    store.run(Command.ResumeAgent(agent, "/src/app", null, "history"))
    assertTrue(state.workspaces.isEmpty())
    assertEquals(0, saver.changes)
    host.finishPrepared()
    flush()
    assertEquals(3, state.workspaces.size)
    assertEquals(a, host.lives[state.workspaces.first().tabs.single().terminal])
  }

  @Test
  fun aQuitWhileTheKeptTerminalsConnectMakesNoTabs() {
    host.kept = KeptTerminals(setOf(a), emptyMap())
    host.holdPrepared = true
    restore(SavedTab(live = a))
    store.run(Command.Quit)
    host.finishPrepared()
    flush()
    assertTrue(state.workspaces.isEmpty())
    assertTrue(host.created.isEmpty())
    assertTrue(saver.saved.isEmpty())
  }

  @Test
  fun withNothingToConnectTheTabsComeBackAtOnce() {
    host.holdPrepared = true
    restore(SavedTab("/src/app", agent))
    assertEquals(1, terminals().size)
  }

  @Test
  fun aTabWhoseProgramEndedWhileNikolWasClosedDoesNotComeBack() {
    host.kept = KeptTerminals(setOf(a), mapOf(b to 0))
    restore(SavedTab(live = a), SavedTab(live = b))
    assertEquals(listOf(a), terminals().map { host.lives[it] })
  }

  @Test
  fun keptTerminalsNoTabComesBackToAreEnded() {
    host.kept = KeptTerminals(setOf(a, b, c), emptyMap())
    restore(SavedTab(live = a), SavedTab(worker = true, live = b))
    assertEquals(setOf(b, c), host.discarded)
  }

  @Test
  fun aKeptWorkerKeepsItsRunAndIsNotRestored() {
    host.kept = KeptTerminals(setOf(a, b), emptyMap())
    restore(SavedTab("/src/app", agent, live = a), SavedTab("/src/app", agent, worker = true, run = run, live = b))
    val worker = terminals()[1]
    assertEquals(null, host.inputs[worker])
    val restored = state.runs.getValue(RunId(4))
    assertEquals(worker, restored.terminal)
    assertFalse(restored.restored)
    assertTrue(state.workspaces.single().tabs[1].id in state.workerTabs)
  }

  @Test
  fun aKeptWorkerWhoseRunFolderIsGoneIsEnded() {
    runFolders = emptySet()
    host.kept = KeptTerminals(setOf(a, b), emptyMap())
    restore(SavedTab("/src/app", agent, live = a), SavedTab("/src/app", agent, worker = true, run = run, live = b))
    assertTrue(state.runs.isEmpty())
    assertEquals(1, state.workspaces.single().tabs.size)
    assertEquals(setOf(b), host.discarded)
  }

  @Test
  fun withTheServerOutOfReachKeptTabsResumeNothingAndKeptWorkersStayOut() {
    host.kept = KeptTerminals.UNREACHABLE
    restore(SavedTab("/src/app", agent, live = a), SavedTab("/src/app", agent, worker = true, run = run, live = b), SavedTab("/src/app", agent))
    val tabs = terminals()
    assertEquals(2, tabs.size)
    assertEquals(null, host.inputs[tabs[0]])
    assertEquals("claude --resume $session\r", host.inputs[tabs[1]])
  }

  // The log runs from the terminal's start: an agent that exited there before the quit had its workers closed then, not the ones kept now.
  @Test
  fun aShellReturnBeforeTheQuitDoesNotCloseKeptWorkers() {
    host.kept = KeptTerminals(setOf(a, b), emptyMap())
    restore(SavedTab("/src/app", agent, live = a), SavedTab("/src/app", agent, worker = true, run = run, live = b))
    val caller = terminals()[0]
    replay(
      caller,
      PastEvent.Foreground(9_000, "claude", isShell = false),
      status(8_500, State.DONE),
      PastEvent.Foreground(8_000, "zsh", isShell = true),
      PastEvent.Foreground(7_000, "claude", isShell = false),
      PastEvent.Detached(6_000),
    )
    assertEquals(2, state.workspaces.single().tabs.size)
  }

  // A worker reused with send reports done and then works again: only where it stands now counts toward the idle limit.
  @Test
  fun aKeptWorkerThatWasDoneBeforeAndWorksNowIsNotClosedAsIdle() {
    store = store(Settings(workers = WorkerSettings(idleLimit = 1)))
    host.kept = KeptTerminals(setOf(a, b, c), emptyMap())
    val second = run.copy(id = 5, folder = "/runs/5-1")
    runFolders = setOf("/runs/4-1", "/runs/5-1")
    restore(
      SavedTab("/src/app", agent, live = a),
      SavedTab("/src/app", agent, worker = true, run = run, live = b),
      SavedTab("/src/app", agent, worker = true, run = second, live = c),
    )
    val (_, first, other) = terminals()
    val claude = PastEvent.Foreground(9_000, "claude", isShell = false)
    replay(other, claude, status(8_000, State.DONE), PastEvent.Detached(7_000))
    replay(first, claude, status(8_000, State.DONE), status(7_500, State.WORKING), PastEvent.Detached(7_000))
    assertEquals(3, state.workspaces.single().tabs.size)
  }

  @Test
  fun aTabKeptOutOfReachIsSavedAsItWasSoThatALaterLaunchFindsItsProgram() {
    host.kept = KeptTerminals.UNREACHABLE
    restore(SavedTab("/src/app", agent, live = a))
    store.run(Command.Quit)
    assertEquals(SavedTab("/src/app", agent, live = a), saver.saved.last().workspaces.single().tabs.single())
  }

  @Test
  fun aKeptWorkerWhoseCallerEndedIsEnded() {
    host.kept = KeptTerminals(setOf(b), mapOf(a to 0))
    restore(SavedTab("/src/app", agent, live = a), SavedTab("/src/app", agent, worker = true, run = run, live = b))
    assertTrue(state.runs.isEmpty())
    assertEquals(setOf(b), host.discarded)
  }

  @Test
  fun reportsBeforeTheQuitAreSeenAndThoseAfterMakeOneNotice() {
    host.kept = KeptTerminals(setOf(a, b), emptyMap())
    restore(SavedTab(live = a), SavedTab(live = b))
    val (seen, fresh) = terminals()
    val program = PastEvent.Foreground(9_000, "claude", isShell = false)
    replay(seen, program, status(8_000, State.WORKING), status(7_000, State.DONE), PastEvent.Detached(6_000))
    assertFalse(state.terminals.getValue(seen).agent.hasUnread)
    assertTrue(state.notices.isEmpty())
    replay(fresh, program, status(8_000, State.WORKING), PastEvent.Detached(6_000), status(5_000, State.DONE))
    assertEquals(listOf(NoticeKind.DONE), state.notices.map { it.kind })
  }

  @Test
  fun aProgramThatExitedWhileNikolWasClosedLeavesNoWorkingRecord() {
    host.kept = KeptTerminals(setOf(a), emptyMap())
    restore(SavedTab(live = a))
    val id = terminals().single()
    replay(id, PastEvent.Foreground(3_000, "claude", isShell = false), status(2_000, State.WORKING), PastEvent.Foreground(1_000, "zsh", isShell = true))
    assertTrue(state.terminals.getValue(id).agent.isEmpty)
  }

  @Test
  fun aReplayedReportCountsWhileTheShellIsInFrontNow() {
    host.kept = KeptTerminals(setOf(a), emptyMap())
    restore(SavedTab(live = a))
    val id = terminals().single()
    host.probes[id] = TerminalProbe("/src", Foreground(1, "zsh", isShell = true))
    replay(id, PastEvent.Foreground(3_000, "claude", isShell = false), status(2_000, State.WORKING))
    assertTrue(state.terminals.getValue(id).agent.records.isNotEmpty())
  }

  @Test
  fun theLayoutSavesEachTabsLiveId() {
    host.kept = KeptTerminals(setOf(a), emptyMap())
    restore(SavedTab(live = a))
    host.probes[terminals().single()] = TerminalProbe("/src", null, live = a)
    store.run(Command.Quit)
    assertEquals(a, saver.saved.last().workspaces.single().tabs.single().live)
  }

  @Test
  fun quitWithKeepLeavesTheProgramsRunning() {
    store = store(Settings(keepProgramsOnQuit = true))
    store.run(Command.CreateWorkspace())
    store.run(Command.Quit)
    assertTrue(host.keptOnQuit)
    assertTrue(host.closed.isEmpty())
  }

  @Test
  fun optionTurnsQuitTheOtherWay() {
    store.run(Command.CreateWorkspace())
    store.run(Command.QuitTheOtherWay)
    assertTrue(host.keptOnQuit)
    val other = FakeHost()
    val keeping = AppStore(other, FakeClipboard(), LoadedSettings(Settings(keepProgramsOnQuit = true), SettingsLoad.OK), {}, saver) { it() }
    keeping.run(Command.CreateWorkspace())
    keeping.run(Command.QuitTheOtherWay)
    assertFalse(other.keptOnQuit)
    assertEquals(1, other.closed.size)
  }

  @Test
  fun withoutRestoringWorkspacesQuitEndsTheProgramsAnyway() {
    store = store(Settings(keepProgramsOnQuit = true, restoreWorkspaces = false))
    store.run(Command.CreateWorkspace())
    store.run(Command.Quit)
    assertFalse(host.keptOnQuit)
    assertEquals(1, host.closed.size)
  }
}
