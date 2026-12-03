package io.github.mataku.nikol.docshots

import io.github.mataku.nikol.session.TerminalSession
import io.github.mataku.nikol.settings.SidebarLayout
import io.github.mataku.nikol.state.TerminalId
import io.github.mataku.nikol.state.leaves
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.vt.RowData
import java.nio.file.Files
import kotlin.io.path.Path
import kotlin.io.path.readText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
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

  private fun awaitFirstRow(session: TerminalSession, expected: String) {
    val deadline = System.nanoTime() + 5_000_000_000L
    while (firstRow(session) != expected) {
      if (System.nanoTime() > deadline) fail("first row is '${firstRow(session)}', not '$expected'")
      Thread.sleep(10)
    }
  }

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
  fun everyModASceneTurnsOnIsAnExampleThatShipsTurnedOff() {
    for ((name, build) in SCENES) {
      for (id in build().mods - FOOTER) {
        val manifest = Path("examples/mods", id, "manifest.json").readText()
        assertTrue("\"enabled\": false" in manifest, "scene $name: examples/mods/$id cannot be turned on by the scene")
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
      work.toFile().deleteRecursively()
    }
  }

  @Test
  fun anAgentScreenLeavesTheCursorInItsInputLine() {
    for ((draw, input) in listOf(claudeCodeScreen("task", working = true) to "> ", codexScreen("task") to "› ", orchestratorScreen("task") to "> ")) {
      val session = TerminalSession(ScriptedProcess("agent", "/", draw), GridSize(80, 30), Theme.DEFAULT) {}.also { sessions += it }
      session.start()
      val deadline = System.nanoTime() + 5_000_000_000L
      while (cursorRowText(session) != input.trimEnd()) {
        if (System.nanoTime() > deadline) fail("the cursor is on '${cursorRowText(session)}', not the input line '$input'")
        Thread.sleep(10)
      }
    }
  }

  private fun cursorRowText(session: TerminalSession): String {
    val rows = HashMap<Int, String>()
    val frame = session.readFrame(true) { index, data -> rows[index] = text(data) }
    return rows[frame.cursorY].orEmpty()
  }

  @Test
  fun theFirstPictureIsOnTheDefaultThemeAndTheOthersOnNeon() {
    for ((name, build) in SCENES) assertSame(if (name == "hero") Theme.DEFAULT else Theme.NEON, build().state.theme, "scene $name")
  }

  @Test
  fun everySceneNestsTheAgentsUnderTheirWorkspaces() {
    for ((name, build) in SCENES) assertEquals(SidebarLayout.NESTED, build().state.settings.sidebar.layout, "scene $name")
  }

  @Test
  fun theFirstPictureSplitsItsTabSoThatTheFocusedPaneShowsThePrismLine() {
    assertTrue(SCENES.getValue("hero")().state.workspaces.first().splits.isNotEmpty())
  }

  @Test
  fun theMarkdownModFindsTheNotesAsTheFileItOpenedLast() {
    val work = Files.createTempDirectory("doc-shots-test")
    try {
      val notes = openedMarkdown(work.resolve("home"), work.resolve("mod-data"))
      assertTrue(notes.readText().startsWith("# Find bar"))
      assertEquals(notes.toString(), work.resolve("mod-data/markdown/last.txt").readText())
    } finally {
      work.toFile().deleteRecursively()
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
    val process = ScriptedProcess("fish", "/", { size -> "${size.cols} columns" })
    val session = TerminalSession(process, GridSize(40, 10), Theme.DEFAULT) {}.also { sessions += it }
    session.start()
    awaitFirstRow(session, "40 columns")
    session.resize(GridSize(60, 10), 8, 16)
    awaitFirstRow(session, "60 columns")
  }
}
