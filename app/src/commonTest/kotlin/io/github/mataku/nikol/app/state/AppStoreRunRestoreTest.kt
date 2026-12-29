package io.github.mataku.nikol.app.state

import io.github.mataku.nikol.app.persist.SavedAgent
import io.github.mataku.nikol.app.persist.SavedLayout
import io.github.mataku.nikol.app.persist.SavedRun
import io.github.mataku.nikol.app.persist.SavedTab
import io.github.mataku.nikol.app.persist.SavedWorkspace
import io.github.mataku.nikol.app.delegation.ResumeScripts
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.app.delegation.elapsedMillis
import io.github.mataku.nikol.settings.core.LoadedSettings
import io.github.mataku.nikol.settings.core.Settings
import io.github.mataku.nikol.settings.core.SettingsLoad
import io.github.mataku.nikol.settings.core.WorkerSettings
import io.github.mataku.nikol.terminal.runtime.GridSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppStoreRunRestoreTest {
  private val session = "7a9412ae-d34d-4fa9-9053-1dcc88c96070"
  private val host = FakeHost()
  private val written = LinkedHashMap<Int, String>()
  private var runFolders = setOf("/runs/4-1")
  private val scripts = object : ResumeScripts {
    override fun isRunFolder(folder: String) = folder in runFolders

    override fun write(run: Int, script: String): String = "/nikol/resume/$run.sh".also { written[run] = script }
  }
  private val store = AppStore(host, FakeClipboard(), LoadedSettings(Settings(), SettingsLoad.OK), resumeScripts = scripts) { it() }
  private val state get() = store.state.value

  private val run = SavedRun(4, "claude", "/runs/4-1", 0, "opus", "high", "/src/app")

  private fun layout(worker: SavedTab, nextRun: Int? = null) = SavedLayout(
    workspaces = listOf(SavedWorkspace(0, listOf(SavedTab("/src/app", SavedAgent("claude-code", session)), worker))),
    nextRun = nextRun,
  )

  private val worker = SavedTab("/src/app", SavedAgent("claude-code", session), worker = true, run = run)

  private fun restore(layout: SavedLayout) = store.run(Command.RestoreWorkspaces(layout, null))

  private fun workerTerminal(): TerminalId = state.workspaces.single().tabs[1].terminal

  @Test
  fun aWorkerResumesWithItsRightsAndItsRunComesBack() {
    restore(layout(worker))
    assertEquals(" sh '/nikol/resume/4.sh'\r", host.inputs[workerTerminal()])
    assertTrue(written.getValue(4).contains("'--permission-mode' 'auto'"), written.getValue(4))
    val restored = state.runs.getValue(RunId(4))
    assertEquals(workerTerminal(), restored.terminal)
    assertEquals(state.workspaces.single().tabs[0].id, restored.caller)
    assertEquals(true, restored.restored)
    assertEquals("opus", restored.model)
    assertEquals(state.workspaces.single().tabs[1].id in state.workerTabs, true)
  }

  @Test
  fun aRestoredRunKeepsItsRoleAndHasNoTaskOrStartTime() {
    restore(layout(worker.copy(run = run.copy(role = "review"))))
    val restored = state.runs.getValue(RunId(4))
    assertEquals("review", restored.role)
    assertEquals(null, restored.task)
    assertEquals(null, restored.startedAt)
    assertEquals(null, restored.elapsedMillis(now = 60_000))
  }

  @Test
  fun restoredIdleWorkersOverTheLimitCloseTheEarliestStartedFirst() {
    val limited = AppStore(host, FakeClipboard(), LoadedSettings(Settings(workers = WorkerSettings(idleLimit = 2)), SettingsLoad.OK), resumeScripts = scripts, clock = { 1_000L }) { it() }
    runFolders = setOf("/runs/4-1", "/runs/5-1", "/runs/6-1")
    val workers = listOf(6, 4, 5).map { id -> worker.copy(run = run.copy(id = id, folder = "/runs/$id-1")) }
    limited.run(Command.RestoreWorkspaces(SavedLayout(workspaces = listOf(SavedWorkspace(0, listOf(layout(worker).workspaces.single().tabs[0]) + workers))), null))
    assertEquals(listOf(limited.state.value.runs.getValue(RunId(4)).terminal), host.closed)
  }

  @Test
  fun aSavedActiveWorkerComesBackAsItsCallerAndIsNeverSplit() {
    val saved = layout(worker)
    restore(saved.copy(workspaces = listOf(saved.workspaces.single().copy(activeTab = 1))))
    val workspace = state.workspaces.single()
    assertEquals(workspace.tabs[0].id, workspace.activeTab)
    store.run(Command.SplitPane(Axis.HORIZONTAL, GridSize(120, 40)))
    val split = state.workspaces.single().splits.single()
    assertTrue(workspace.tabs[1].id !in split.root.leaves)
  }

  @Test
  fun newRunsTakeIdsAboveTheSavedOnes() {
    restore(layout(worker, nextRun = 9))
    assertEquals(9, state.nextRun)
    restore(layout(worker.copy(run = null)))
    assertEquals(9, state.nextRun)
  }

  @Test
  fun theNextRunIdIsAboveARestoredRunEvenWithoutASavedCount() {
    restore(layout(worker))
    assertEquals(5, state.nextRun)
  }

  @Test
  fun aWorkerWhoseRunCannotComeBackIsNotRestored() {
    val cannot = listOf(
      worker.copy(agent = SavedAgent("claude-code")),
      worker.copy(run = run.copy(directory = null)),
      worker.copy(run = run.copy(folder = "/elsewhere")),
      worker.copy(run = run.copy(agent = "gemini")),
      worker.copy(run = run.copy(callerTab = 1)),
      worker.copy(run = run.copy(callerTab = 5)),
      worker.copy(run = null),
    )
    for (tab in cannot) {
      val before = state.runs.size
      restore(layout(tab))
      assertEquals(before, state.runs.size, "$tab")
      assertEquals(1, state.workspaces.last().tabs.size, "$tab")
    }
    assertTrue(written.isEmpty())
  }

  @Test
  fun aWorkerWhoseCallerDoesNotResumeAnAgentIsNotRestored() {
    for (caller in listOf(SavedTab("/src/app"), SavedTab("/src/app", SavedAgent("claude-code", session), worker = true))) {
      restore(SavedLayout(workspaces = listOf(SavedWorkspace(0, listOf(caller, worker)))))
      assertEquals(1, state.workspaces.last().tabs.size, "$caller")
    }
    assertTrue(state.runs.isEmpty())
    assertTrue(written.isEmpty())
  }

  @Test
  fun droppingAWorkerKeepsTheRestPointingAtTheSameTabs() {
    val orphan = SavedTab("/src/app", SavedAgent("claude-code", session), worker = true)
    val shell = SavedTab("/src/other")
    restore(
      SavedLayout(
        activeWorkspace = 1,
        workspaces = listOf(
          SavedWorkspace(0, listOf(orphan)),
          SavedWorkspace(3, listOf(orphan, SavedTab("/src/app", SavedAgent("claude-code", session)), worker.copy(run = run.copy(callerTab = 1)), shell)),
        ),
      ),
    )
    val workspace = state.workspaces.single()
    assertEquals(listOf("/src/app", "/src/app", "/src/other"), workspace.tabs.map { host.directories[it.terminal] })
    assertEquals(workspace.tabs[0].id, state.runs.getValue(RunId(4)).caller)
    assertEquals(workspace.tabs[1].id, state.runs.getValue(RunId(4)).tab)
    assertEquals(workspace.tabs[2].id, workspace.activeTab)
    assertEquals(workspace.id, state.activeWorkspace)
  }

  @Test
  fun aLayoutOfOnlyOrphanedWorkersOpensANewWorkspace() {
    restore(SavedLayout(workspaces = listOf(SavedWorkspace(0, listOf(worker.copy(run = null))))))
    val workspace = state.workspaces.single()
    assertEquals(1, workspace.tabs.size)
    assertNull(host.inputs[workspace.tabs.single().terminal])
    assertEquals(false, state.terminals.getValue(workspace.tabs.single().terminal).worker)
  }

  @Test
  fun aWorkerResumesInTheFolderItWasStartedInNotWhereItsTabLastWas() {
    restore(layout(worker.copy(directory = "/tmp/elsewhere")))
    assertTrue(written.getValue(4).startsWith("#!/bin/sh\ncd '/src/app' || exit 1\n"), written.getValue(4))
  }

  @Test
  fun twoTabsClaimingOneRunGiveItToTheFirst() {
    restore(SavedLayout(workspaces = listOf(SavedWorkspace(0, listOf(SavedTab("/src/app", SavedAgent("claude-code", session)), worker, worker)))))
    assertEquals(1, state.runs.size)
    assertEquals(state.workspaces.single().tabs[1].terminal, state.runs.getValue(RunId(4)).terminal)
    assertEquals(2, state.workspaces.single().tabs.size)
  }

  @Test
  fun anOrdinaryTabIsNotAWorker() {
    restore(layout(SavedTab("/src/app")))
    assertNull(state.runs[RunId(4)])
    assertEquals(false, state.terminals.getValue(workerTerminal()).worker)
  }
}
