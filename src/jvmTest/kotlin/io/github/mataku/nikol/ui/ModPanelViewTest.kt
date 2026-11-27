package io.github.mataku.nikol.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.mod.ModFiles
import io.github.mataku.nikol.mod.ModHost
import io.github.mataku.nikol.mod.ModPanel
import io.github.mataku.nikol.mod.ModResult
import io.github.mataku.nikol.mod.ModTree
import io.github.mataku.nikol.mod.QuickJsEngine
import io.github.mataku.nikol.mod.modTree
import io.github.mataku.nikol.terminal.Theme
import org.jetbrains.skia.Bitmap
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ModPanelViewTest {
  private companion object {
    const val SESSION = "7a9412ae-d34d-4fa9-9053-1dcc88c96070"
  }

  private val home: Path = Files.createTempDirectory("nikol-mod-home")

  @AfterTest
  fun cleanUp() {
    home.toFile().deleteRecursively()
  }

  private fun timelineTree(): ModTree.Shown {
    home.resolve(".local/state/agent-timeline").createDirectories().resolve("$SESSION.json").writeText(
      """
      {"version":1,"terminal":"t1","agent":"claude","updatedAt":1,"plan":{"title":"Ship the mod spike","percent":42,"done":3,"total":7,"tasks":[
        {"id":"1","title":"Read QuickJs4j","status":"done","share":0.142857,"children":[]},
        {"id":"2","title":"Wrap the engine","status":"done","share":0.142857,"children":[]},
        {"id":"3","title":"Build the panel","status":"in_progress","share":0.428571,"note":"drawing the rails","children":[
          {"id":"3.1","title":"Tree of components","status":"done","share":0.142857,"children":[]},
          {"id":"3.2","title":"Progress bar","status":"in_progress","share":0.142857,"note":"whole pixels","children":[]},
          {"id":"3.3","title":"Rails","status":"blocked","share":0.142857,"note":"needs a token","children":[]}
        ]},
        {"id":"4","title":"Measure","status":"pending","share":0.142857,"children":[]},
        {"id":"5","title":"Report","status":"pending","share":0.142857,"children":[]}
      ]}}
      """,
    )
    val files = ModFiles(home)
    val host = object : ModHost {
      override fun readTextFile(path: String): String? = files.read(path)

      override fun listFolder(path: String): String? = files.list(path)

      override fun watchFolder(path: String) {}

      override fun timerAfter(millis: Long, id: String) {}

      override fun run(name: String, argsJson: String) {}
    }
    QuickJsEngine(host).use { engine ->
      engine.load(File("examples/mods/timeline/main.js").readText()).let { assertIs<ModResult.Reply>(it, (it as? ModResult.Failed)?.message) }
      val state = """{"workspaces":[{"id":1,"name":"nikol","active":true,"tabs":[{"id":1,"name":"Claude Code","directory":"","active":true,"agents":[],"session":"$SESSION"}]}],"focused":true}"""
      val reply = assertIs<ModResult.Reply>(engine.dispatch("""{"start":true,"state":$state}"""))
      return assertIs<ModTree.Shown>(modTree(reply.json))
    }
  }

  @Test
  fun theExampleTimelineDrawsItsProgressBarFromTheFirstLeaf() {
    val panel = ModPanel("Timeline", timelineTree().node, error = null)
    val scene = ImageComposeScene(280, 500, Density(1f)) { ModPanelView(panel, Theme.DEFAULT, {}, Modifier.fillMaxSize()) }
    val bitmap = Bitmap.makeFromImage(scene.render())
    scene.close()

    val done = opaque(Theme.DEFAULT.agentMarks.unread)
    val bar = (0 until bitmap.height).first { y -> bitmap.getColor(14, y) == done }
    assertEquals(done, bitmap.getColor(15, bar))
  }

  // Rows sit with no gap between them, so the line joining two done tasks has no break where one row ends and the next begins.
  @Test
  fun theLineBetweenTwoDotsHasNoBreak() {
    val panel = ModPanel("Timeline", timelineTree().node, error = null)
    val scene = ImageComposeScene(280, 500, Density(1f)) { ModPanelView(panel, Theme.DEFAULT, {}, Modifier.fillMaxSize()) }
    val bitmap = Bitmap.makeFromImage(scene.render())
    scene.close()

    val x = 21
    val done = opaque(Theme.DEFAULT.agentMarks.unread)
    // Runs of the done colour down that column; the progress bar is 4 px tall, a top-level dot 10 px.
    val runs = (0 until bitmap.height).filter { bitmap.getColor(x, it) == done }
      .fold(mutableListOf<IntRange>()) { found, y ->
        if (found.isNotEmpty() && found.last().last == y - 1) found[found.lastIndex] = found.last().first..y else found += y..y
        found
      }
      .filter { it.count() >= 6 }
    val firstDotEnd = runs[0].last
    val secondDotStart = runs[1].first
    val background = opaque(Theme.DEFAULT.chrome)
    assertEquals(emptyList(), (firstDotEnd + 1 until secondDotStart).filter { bitmap.getColor(x, it) == background })
  }

  @Test
  fun writesAShotWhenAsked() {
    val directory = System.getProperty("nikol.shots") ?: return
    val panel = ModPanel("Timeline", timelineTree().node, error = null)
    val shot = ImageComposeScene(560, 900, Density(2f)) { ModPanelView(panel, Theme.DEFAULT, {}, Modifier.fillMaxSize(), topInset = 28.dp) }
    File(directory).mkdirs()
    File(directory, "mod-timeline.png").writeBytes(shot.render().encodeToData()!!.bytes)
    shot.close()
  }
}
