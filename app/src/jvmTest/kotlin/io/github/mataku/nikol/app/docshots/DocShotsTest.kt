package io.github.mataku.nikol.app.docshots

import io.github.mataku.nikol.app.NEEDS_NATIVE_FILES
import io.github.mataku.nikol.test.support.macOnly
import kotlin.io.path.deleteRecursively
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import io.github.mataku.nikol.app.session.TerminalSession
import io.github.mataku.nikol.app.state.TerminalId
import io.github.mataku.nikol.app.state.leaves
import io.github.mataku.nikol.app.terminal.GridSize
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.app.vt.RowData
import java.nio.file.Files
import kotlin.io.path.Path
import kotlin.io.path.readText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

// The columns of half the doc-shots window's terminal area, a little under what it shows.
private const val HALF_WIDTH = 58

class DocShotsTest {
  private val sessions = ArrayList<TerminalSession>()

  @AfterTest
  fun releaseAll() = sessions.forEach { it.release() }

  private fun firstRow(session: TerminalSession): String {
    var row = ""
    session.readFrame(true) { index, data -> if (index == 0) row = text(data) }
    return row
  }

  private fun text(row: RowData) = row.codepoints.joinToString("") { if (it == 0) " " else String(Character.toChars(it)) }.trimEnd()

  private fun awaitScreen(session: TerminalSession, failure: () -> String, done: () -> Boolean) = try {
    runBlocking { withTimeout(5_000) { while (!done()) session.changed.receive() } }
  } catch (e: TimeoutCancellationException) {
    fail(failure())
  }

  private fun awaitFirstRow(session: TerminalSession, expected: String) =
    awaitScreen(session, { "first row is '${firstRow(session)}', not '$expected'" }) { firstRow(session) == expected }

  @Test
  fun everySceneHasAScreenForEachTerminalItShows() {
    for ((name, build) in SCENES) {
      val scene = build()
      val shown = scene.state.workspaces.flatMap { workspace -> workspace.tabs.map { it.terminal } }.toSet()
      assertEquals(shown, scene.screens.keys, "scene $name")
      assertEquals(shown, scene.state.terminals.keys, "scene $name")
    }
  }

  @Test
  fun everyLensASceneTurnsOnIsAnExampleThatShipsTurnedOff() {
    for ((name, build) in SCENES) {
      for (id in build().lenses - FOOTER) {
        val manifest = Path("examples/lenses", id, "manifest.json").readText()
        assertTrue("\"enabled\": false" in manifest, "scene $name: examples/lenses/$id cannot be turned on by the scene")
      }
    }
  }

  @Test
  fun theFakeDockerPrintsOneContainerPerLineForPsAndNothingElse() {
    val work = Files.createTempDirectory("doc-shots-test")
    try {
      val docker = fakeDocker(work).resolve("docker").toString()
      fun run(vararg args: String) = ProcessBuilder(listOf(docker) + args).start().let { it.inputStream.readAllBytes().decodeToString().also { _ -> it.waitFor() } }
      val listed = run("ps", "-a", "--format", "{{json .}}").lines().filter { it.isNotBlank() }
      assertTrue(listed.size > 1)
      assertTrue(listed.all { it.startsWith("{\"ID\":") })
      assertEquals("", run("stop", "a1"))
    } finally {
      work.deleteRecursively()
    }
  }

  @Test
  fun anAgentScreenLeavesTheCursorInItsInputLine() {
    macOnly(NEEDS_NATIVE_FILES)
    for ((draw, input) in listOf(claudeCodeScreen("task", working = true) to "> ", codexScreen("task") to "› ", orchestratorScreen("task") to "> ")) {
      val session = TerminalSession(ScriptedProcess("agent", "/", draw), GridSize(80, 30), Theme.DEFAULT) {}.also { sessions += it }
      session.start()
      awaitScreen(session, { "the cursor is on '${cursorRowText(session)}', not the input line '$input'" }) { cursorRowText(session) == input.trimEnd() }
    }
  }

  private fun cursorRowText(session: TerminalSession): String {
    val rows = HashMap<Int, String>()
    val frame = session.readFrame(true) { index, data -> rows[index] = text(data) }
    return rows[frame.cursorY].orEmpty()
  }

  @Test
  fun theMarkdownLensFindsTheNotesAsTheFileItOpenedLast() {
    val work = Files.createTempDirectory("doc-shots-test")
    try {
      val notes = openedMarkdown(work.resolve("home"), work.resolve("lens-data"))
      assertTrue(notes.readText().startsWith("# Find bar"))
      assertEquals(notes.toString(), work.resolve("lens-data/markdown/last.txt").readText())
    } finally {
      work.deleteRecursively()
    }
  }

  @Test
  fun theSplitPanesOfTheFirstPictureFitTheirLinesInHalfTheWidth() {
    val hero = SCENES.getValue("hero")()
    val panes = hero.state.workspaces.first().splits.single().root.leaves.map { TerminalId(it.value) }
    for (pane in panes) {
      val longest = hero.screens.getValue(pane).draw(GridSize(HALF_WIDTH, 30)).split("\r\n").maxOf { visible(it).length }
      assertTrue(longest <= HALF_WIDTH, "pane ${pane.value} has a line of $longest columns")
    }
  }

  private fun visible(line: String) = line.replace(Regex("\u001b\\[[0-9;?]*[A-Za-z]"), "")

  @Test
  fun aScriptedProgramDrawsItsScreenAgainForANewSize() {
    macOnly(NEEDS_NATIVE_FILES)
    val process = ScriptedProcess("fish", "/", { size -> "${size.cols} columns" })
    val session = TerminalSession(process, GridSize(40, 10), Theme.DEFAULT) {}.also { sessions += it }
    session.start()
    awaitFirstRow(session, "40 columns")
    session.resize(GridSize(60, 10), 8, 16)
    awaitFirstRow(session, "60 columns")
  }
}
