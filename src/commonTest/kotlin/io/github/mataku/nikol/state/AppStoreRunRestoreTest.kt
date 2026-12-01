package io.github.mataku.nikol.state

import io.github.mataku.nikol.persist.SavedAgent
import io.github.mataku.nikol.persist.SavedLayout
import io.github.mataku.nikol.persist.SavedRun
import io.github.mataku.nikol.persist.SavedTab
import io.github.mataku.nikol.persist.SavedWorkspace
import io.github.mataku.nikol.run.ResumeScripts
import io.github.mataku.nikol.run.RunId
import io.github.mataku.nikol.settings.LoadedSettings
import io.github.mataku.nikol.settings.Settings
import io.github.mataku.nikol.settings.SettingsLoad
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
    assertEquals("sh '/nikol/resume/4.sh'\r", host.inputs[workerTerminal()])
    assertTrue(written.getValue(4).contains("'--permission-mode' 'auto'"), written.getValue(4))
    val restored = state.runs.getValue(RunId(4))
    assertEquals(workerTerminal(), restored.terminal)
    assertEquals(state.workspaces.single().tabs[0].id, restored.caller)
    assertEquals(true, restored.restored)
    assertEquals("opus", restored.model)
    assertEquals(state.workspaces.single().tabs[1].id in state.workerTabs, true)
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
  fun aWorkerWhoseRunCannotComeBackOpensAShellAndStaysAWorker() {
    val cannot = listOf(
      worker.copy(agent = SavedAgent("claude-code")),
      worker.copy(run = run.copy(directory = null)),
      worker.copy(run = run.copy(folder = "/elsewhere")),
      worker.copy(run = run.copy(agent = "gemini")),
      worker.copy(run = run.copy(callerTab = 1)),
      worker.copy(run = run.copy(callerTab = 5)),
    )
    for (tab in cannot) {
      val before = state.runs.size
      restore(layout(tab))
      val terminal = state.workspaces.last().tabs[1].terminal
      assertEquals(before, state.runs.size, "$tab")
      assertNull(host.inputs[terminal], "$tab")
      assertEquals(true, state.terminals.getValue(terminal).worker, "$tab")
    }
    assertTrue(written.isEmpty())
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
    assertEquals(true, state.terminals.getValue(state.workspaces.single().tabs[2].terminal).worker)
  }

  @Test
  fun anOrdinaryTabIsNotAWorker() {
    restore(layout(SavedTab("/src/app")))
    assertNull(state.runs[RunId(4)])
    assertEquals(false, state.terminals.getValue(workerTerminal()).worker)
  }
}
