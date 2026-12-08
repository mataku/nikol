package io.github.mataku.nikol.app.ui

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.lens.runtime.LensHost
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.LensPanel
import io.github.mataku.nikol.lens.core.LensPopup
import io.github.mataku.nikol.lens.runtime.LensResult
import io.github.mataku.nikol.lens.runtime.LensTree
import io.github.mataku.nikol.lens.runtime.QuickJsEngine
import io.github.mataku.nikol.lens.runtime.lensTree
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.settings.core.terminal.Theme
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import io.github.mataku.nikol.ui.core.opaque
import org.jetbrains.skia.Bitmap
import java.io.File
import kotlin.test.Test
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LensPopupViewTest {
  private val blocked = opaque(Theme.DEFAULT.agentMarks.blocked)

  private fun draw(tree: LensNode, popup: LensPopup, width: Int = 800, height: Int = 600): Bitmap {
    val panel = LensPanel("Containers", tree, error = null, id = "containers", popup = popup)
    val scene = ImageComposeScene(width, height, Density(1f)) {
      LensPopupView("containers", panel, Theme.DEFAULT, KeyMap.DEFAULT, {}, {}, {}, { _, _ -> }, {}, topInset = 0.dp)
    }
    scene.render()
    return Bitmap.makeFromImage(scene.render()).also { scene.close() }
  }

  private fun Bitmap.rowsWith(color: Int): List<Int> = (0 until height).filter { y -> (0 until width).any { x -> getColor(x, y) == color } }

  // A list longer than the popup scrolls within it, and what comes after the list still shows inside the popup.
  @Test
  fun whatFollowsALongListStaysInsideThePopup() {
    val rows = (1..60).map { LensNode.Button("row-$it", listOf(LensNode.Row(listOf(LensNode.Text("container $it")), height = 30))) }
    val tree = LensNode.Column(
      listOf(
        LensNode.Text("Containers"),
        LensNode.Divider(),
        LensNode.Scroll(rows),
        LensNode.Divider(),
        LensNode.Row(listOf(LensNode.Dot("status.blocked", size = 12)), height = 28),
      ),
    )
    val bitmap = draw(tree, LensPopup(width = 600, maxHeight = 0.5))
    val footer = bitmap.rowsWith(blocked)
    assertTrue(footer.isNotEmpty(), "the row after the list is not drawn")
    assertTrue(footer.max() <= 40 + 300, "the row after the list is drawn at ${footer.max()}, below the popup's 340")
  }

  @Test
  fun theContainersExampleListsWhatDockerPrintsAndSelectsTheFirstContainer() {
    val runs = mutableListOf<String>()
    val host = object : LensHost {
      override fun readTextFile(path: String): String? = null

      override fun listFolder(path: String): String? = null

      override fun home(): String = "/Users/me"

      override fun watchFolder(path: String) {}

      override fun timerAfter(millis: Long, id: String) {}

      override fun run(name: String, argsJson: String) {}

      override fun exec(argsJson: String) {
        runs += argsJson
      }
    }
    val tree = QuickJsEngine(host).use { engine ->
      assertIs<LensResult.Reply>(engine.load(File("examples/lenses/containers/main.js").readText()))
      engine.dispatch("""{"start":true,"state":{"workspaces":[],"focused":true}}""")
      val printed = """{"ID":"a1","Names":"web","Image":"node:22","State":"running","Status":"Up 2 hours","Labels":"com.docker.compose.project=shop"}"""
      val payload = JsonObject(mapOf("id" to JsonPrimitive("ps"), "command" to JsonPrimitive("ps"), "code" to JsonPrimitive(0), "stdout" to JsonPrimitive(printed), "stderr" to JsonPrimitive("")))
      val listed = engine.dispatch(JsonObject(mapOf("event" to JsonObject(mapOf("name" to JsonPrimitive("exec"), "payload" to payload)))).toString())
      assertIs<LensTree.Shown>(lensTree(assertIs<LensResult.Reply>(listed).json)).node
    }
    assertEquals(1, runs.size)
    assertTrue("\"command\":\"ps\"" in runs.single(), runs.single())
    val rows = assertIs<LensNode.Scroll>(assertIs<LensNode.Column>(assertIs<LensNode.Column>(tree).children[2]).children.single())
    assertEquals("row:a1", rows.reveal)
    assertEquals(listOf(true), rows.children.filterIsInstance<LensNode.Button>().map { it.selected })
    draw(tree, LensPopup(width = 760, maxHeight = 0.7))
  }

  @OptIn(ExperimentalTestApi::class)
  @Test
  fun keysGoToTheLensExceptEscapeAndShortcuts() = runComposeUiTest {
    val commands = mutableListOf<Command>()
    val sent = mutableListOf<String>()
    setContent {
      LensPopupView("containers", null, Theme.DEFAULT, KeyMap.DEFAULT, { commands += it }, {}, { sent += it.toString() }, { _, _ -> }, {}, topInset = 0.dp)
    }
    onNodeWithTag("lens-popup").requestFocus().performKeyInput { pressKey(Key.DirectionDown) }
    onNodeWithTag("lens-popup").performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.R) } }
    onNodeWithTag("lens-popup").performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.T) } }
    onNodeWithTag("lens-popup").performKeyInput { pressKey(Key.Escape) }
    assertEquals(
      listOf(
        """{"key":"down","shift":false,"cmd":false,"alt":false,"ctrl":false}""",
        """{"key":"r","shift":true,"cmd":false,"alt":false,"ctrl":false}""",
      ),
      sent,
    )
    assertEquals(listOf(Command.ClosePopup, Command.CreateTab(), Command.ClosePopup), commands)
  }

  @OptIn(ExperimentalTestApi::class)
  @Test
  fun aFieldInThePopupTypesWhileTheListKeysAndShortcutsStillWork() = runComposeUiTest {
    val commands = mutableListOf<Command>()
    val sent = mutableListOf<String>()
    val changes = mutableListOf<String>()
    val panel = LensPanel("History", LensNode.Column(listOf(LensNode.TextField("q", "", "Search"), LensNode.Text("rows"))), null, "history")
    setContent {
      LensPopupView("history", panel, Theme.DEFAULT, KeyMap.DEFAULT, { commands += it }, {}, { sent += it.toString() }, { id, text -> changes += "$id:$text" }, {}, topInset = 0.dp)
    }
    waitForIdle()
    onNodeWithTag("lens-text-field").performKeyInput { pressKey(Key.N) }
    onNodeWithTag("lens-text-field").performTextInput("ikol")
    onNodeWithTag("lens-text-field").performKeyInput { pressKey(Key.DirectionDown) }
    onNodeWithTag("lens-text-field").performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.T) } }
    waitForIdle()
    // The test's key press types nothing, but it shows the letter is left to the field rather than sent to the lens.
    assertEquals(listOf("q:ikol"), changes)
    assertEquals(listOf("""{"key":"down","shift":false,"cmd":false,"alt":false,"ctrl":false}"""), sent)
    assertEquals(listOf(Command.ClosePopup, Command.CreateTab()), commands)
  }

  @OptIn(ExperimentalTestApi::class)
  @Test
  fun aButtonInsideAnotherTakesItsOwnClicks() = runComposeUiTest {
    val clicked = mutableListOf<String>()
    val row = LensNode.Button("row", listOf(LensNode.Row(listOf(LensNode.Text("web"), LensNode.Button("act", listOf(LensNode.Text("stop")))), height = 30)))
    setContent {
      LensPopupView("containers", LensPanel("Containers", row, null, "containers"), Theme.DEFAULT, KeyMap.DEFAULT, {}, { clicked += it }, {}, { _, _ -> }, {}, topInset = 0.dp)
    }
    onNodeWithText("stop").performClick()
    onNodeWithText("web").performClick()
    assertEquals(listOf("act", "row"), clicked)
  }

  @Test
  fun aShortPopupIsAsTallAsWhatItHolds() {
    val tree = LensNode.Column(listOf(LensNode.Text("Nothing running"), LensNode.Row(listOf(LensNode.Dot("status.blocked", size = 12)), height = 28)))
    val bitmap = draw(tree, LensPopup(width = 600, maxHeight = 0.9))
    val background = opaque(Theme.DEFAULT.chrome)
    val bottom = (0 until bitmap.height).last { y -> bitmap.getColor(400, y) == background }
    assertTrue(bottom < 200, "the popup reaches down to $bottom")
  }
}
