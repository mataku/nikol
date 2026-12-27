package io.github.mataku.nikol.app.control

import io.github.mataku.nikol.app.delegation.AgentRun
import io.github.mataku.nikol.app.delegation.RunId
import io.github.mataku.nikol.app.state.AppState
import io.github.mataku.nikol.app.state.Tab
import io.github.mataku.nikol.app.state.TabId
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.Workspace
import io.github.mataku.nikol.app.state.WorkspaceId
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RunFoldersTest {
  private val root = Files.createTempDirectory("nikol-runs")
  private val runs = root.resolve("runs")
  private var state = AppState()
  private val now = 10_000_000L
  private var owns = true
  private val folders = RunFolders(runs, { state }, { owns }, { now })

  @AfterTest
  fun cleanUp() {
    root.deleteRecursively()
  }

  private fun folder(name: String, bytes: Int = 10, age: Long = 3_600_000L) = Files.createDirectories(runs.resolve(name)).also {
    it.resolve("prompt.md").writeText("x".repeat(bytes))
    Files.setLastModifiedTime(it, FileTime.fromMillis(now - age))
  }

  private fun openRun(folder: String, tabOpen: Boolean = true) {
    val tab = Tab(TabId(1), TerminalId(1))
    state = AppState(
      workspaces = if (tabOpen) listOf(Workspace(WorkspaceId(1), listOf(tab), tab.id)) else emptyList(),
      runs = mapOf(RunId(1) to AgentRun(RunId(1), "claude", tab.id, tab.terminal, runs.resolve(folder).toString(), true, 0L)),
    )
  }

  @Test
  fun theUsageCountsTheFoldersAndTheirBytes() {
    folder("1-1", bytes = 100)
    folder("2-2", bytes = 50)
    assertEquals(RunFolders.Usage(2, 150, cleanable = true), folders.usage())
  }

  @Test
  fun noFolderYetMeansNothingUsed() {
    assertEquals(RunFolders.Usage(0, 0, cleanable = true), folders.usage())
  }

  @Test
  fun aReportNotYetCollectedStaysAfterItsTabCloses() {
    folder("1-1")
    openRun("1-1", tabOpen = false)
    assertEquals(0, folders.clean())
    assertTrue(runs.resolve("1-1").exists())
  }

  @Test
  fun aNikolThatDoesNotAnswerNikolAgentCleansNothing() {
    folder("2-2")
    owns = false
    assertFalse(folders.usage().cleanable)
    assertEquals(0, folders.clean())
    assertTrue(runs.resolve("2-2").exists())
  }

  @Test
  fun cleaningKeepsTheFoldersOfThisSessionsRunsAndOfRunsJustStarting() {
    folder("1-1")
    folder("2-2")
    folder("3-3", age = 1_000)
    openRun("1-1")
    assertEquals(1, folders.clean())
    assertTrue(runs.resolve("1-1").exists())
    assertFalse(runs.resolve("2-2").exists())
    assertTrue(runs.resolve("3-3").exists())
  }

  @Test
  fun cleaningDoesNotGoThroughALinkAWorkerLeft() {
    val outside = Files.createDirectories(root.resolve("outside")).resolve("keep.txt").also { it.writeText("keep") }
    val run = folder("2-2")
    Files.createSymbolicLink(run.resolve("link"), outside.parent)
    Files.setLastModifiedTime(run, FileTime.fromMillis(now - 3_600_000L))
    folders.clean()
    assertFalse(run.exists())
    assertTrue(outside.exists())
  }
}
