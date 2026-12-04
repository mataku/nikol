package io.github.mataku.nikol.ui

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.input.KeyMap
import io.github.mataku.nikol.mod.ModHost
import io.github.mataku.nikol.mod.ModNode
import io.github.mataku.nikol.mod.ModPanel
import io.github.mataku.nikol.mod.ModPopup
import io.github.mataku.nikol.mod.ModResult
import io.github.mataku.nikol.mod.ModTree
import io.github.mataku.nikol.mod.QuickJsEngine
import io.github.mataku.nikol.mod.modTree
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.terminal.Theme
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
import org.jetbrains.skia.Bitmap
import java.io.File
import kotlin.test.Test
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ModPopupViewTest {
  private val blocked = opaque(Theme.DEFAULT.agentMarks.blocked)

  private fun draw(tree: ModNode, popup: ModPopup, width: Int = 800, height: Int = 600): Bitmap {
    val panel = ModPanel("Containers", tree, error = null, id = "containers", popup = popup)
    val scene = ImageComposeScene(width, height, Density(1f)) {
      ModPopupView("containers", panel, Theme.DEFAULT, KeyMap.DEFAULT, {}, {}, {}, { _, _ -> }, {}, topInset = 0.dp)
    }
    scene.render()
    return Bitmap.makeFromImage(scene.render()).also { scene.close() }
  }

  private fun Bitmap.rowsWith(color: Int): List<Int> = (0 until height).filter { y -> (0 until width).any { x -> getColor(x, y) == color } }

  // A list longer than the popup scrolls within it, and what comes after the list still shows inside the popup.
  @Test
  fun whatFollowsALongListStaysInsideThePopup() {
    val rows = (1..60).map { ModNode.Button("row-$it", listOf(ModNode.Row(listOf(ModNode.Text("container $it")), height = 30))) }
    val tree = ModNode.Column(
      listOf(
        ModNode.Text("Containers"),
        ModNode.Divider,
        ModNode.Scroll(rows),
        ModNode.Divider,
        ModNode.Row(listOf(ModNode.Dot("status.blocked", size = 12)), height = 28),
      ),
    )
    val bitmap = draw(tree, ModPopup(width = 600, maxHeight = 0.5))
    val footer = bitmap.rowsWith(blocked)
    assertTrue(footer.isNotEmpty(), "the row after the list is not drawn")
    assertTrue(footer.max() <= 40 + 300, "the row after the list is drawn at ${footer.max()}, below the popup's 340")
  }

  @Test
  fun theContainersExampleListsWhatDockerPrintsAndSelectsTheFirstContainer() {
    val runs = mutableListOf<String>()
    val host = object : ModHost {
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
      assertIs<ModResult.Reply>(engine.load(File("examples/mods/containers/main.js").readText()))
      engine.dispatch("""{"start":true,"state":{"workspaces":[],"focused":true}}""")
      val printed = """{"ID":"a1","Names":"web","Image":"node:22","State":"running","Status":"Up 2 hours","Labels":"com.docker.compose.project=shop"}"""
      val payload = JsonObject(mapOf("id" to JsonPrimitive("ps"), "code" to JsonPrimitive(0), "stdout" to JsonPrimitive(printed), "stderr" to JsonPrimitive("")))
      val listed = engine.dispatch(JsonObject(mapOf("event" to JsonObject(mapOf("name" to JsonPrimitive("exec"), "payload" to payload)))).toString())
      assertIs<ModTree.Shown>(modTree(assertIs<ModResult.Reply>(listed).json)).node
    }
    assertEquals(1, runs.size)
    assertTrue("\"docker\"" in runs.single())
    val rows = assertIs<ModNode.Scroll>(assertIs<ModNode.Column>(assertIs<ModNode.Column>(tree).children[2]).children.single())
    assertEquals("row:a1", rows.reveal)
    assertEquals(listOf(true), rows.children.filterIsInstance<ModNode.Button>().map { it.selected })
    draw(tree, ModPopup(width = 760, maxHeight = 0.7))
  }

  @OptIn(ExperimentalTestApi::class)
  @Test
  fun keysGoToTheModExceptEscapeAndShortcuts() = runComposeUiTest {
    val commands = mutableListOf<Command>()
    val sent = mutableListOf<String>()
    setContent {
      ModPopupView("containers", null, Theme.DEFAULT, KeyMap.DEFAULT, { commands += it }, {}, { sent += it.toString() }, { _, _ -> }, {}, topInset = 0.dp)
    }
    onNodeWithTag("mod-popup").requestFocus().performKeyInput { pressKey(Key.DirectionDown) }
    onNodeWithTag("mod-popup").performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.R) } }
    onNodeWithTag("mod-popup").performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.T) } }
    onNodeWithTag("mod-popup").performKeyInput { pressKey(Key.Escape) }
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
    val panel = ModPanel("History", ModNode.Column(listOf(ModNode.TextField("q", "", "Search"), ModNode.Text("rows"))), null, "history")
    setContent {
      ModPopupView("history", panel, Theme.DEFAULT, KeyMap.DEFAULT, { commands += it }, {}, { sent += it.toString() }, { id, text -> changes += "$id:$text" }, {}, topInset = 0.dp)
    }
    waitForIdle()
    onNodeWithTag("mod-text-field").performKeyInput { pressKey(Key.N) }
    onNodeWithTag("mod-text-field").performTextInput("ikol")
    onNodeWithTag("mod-text-field").performKeyInput { pressKey(Key.DirectionDown) }
    onNodeWithTag("mod-text-field").performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.T) } }
    waitForIdle()
    // The test's key press types nothing, but it shows the letter is left to the field rather than sent to the mod.
    assertEquals(listOf("q:ikol"), changes)
    assertEquals(listOf("""{"key":"down","shift":false,"cmd":false,"alt":false,"ctrl":false}"""), sent)
    assertEquals(listOf(Command.ClosePopup, Command.CreateTab()), commands)
  }

  @OptIn(ExperimentalTestApi::class)
  @Test
  fun aButtonInsideAnotherTakesItsOwnClicks() = runComposeUiTest {
    val clicked = mutableListOf<String>()
    val row = ModNode.Button("row", listOf(ModNode.Row(listOf(ModNode.Text("web"), ModNode.Button("act", listOf(ModNode.Text("stop")))), height = 30)))
    setContent {
      ModPopupView("containers", ModPanel("Containers", row, null, "containers"), Theme.DEFAULT, KeyMap.DEFAULT, {}, { clicked += it }, {}, { _, _ -> }, {}, topInset = 0.dp)
    }
    onNodeWithText("stop").performClick()
    onNodeWithText("web").performClick()
    assertEquals(listOf("act", "row"), clicked)
  }

  @Test
  fun aShortPopupIsAsTallAsWhatItHolds() {
    val tree = ModNode.Column(listOf(ModNode.Text("Nothing running"), ModNode.Row(listOf(ModNode.Dot("status.blocked", size = 12)), height = 28)))
    val bitmap = draw(tree, ModPopup(width = 600, maxHeight = 0.9))
    val background = opaque(Theme.DEFAULT.chrome)
    val bottom = (0 until bitmap.height).last { y -> bitmap.getColor(400, y) == background }
    assertTrue(bottom < 200, "the popup reaches down to $bottom")
  }
}
