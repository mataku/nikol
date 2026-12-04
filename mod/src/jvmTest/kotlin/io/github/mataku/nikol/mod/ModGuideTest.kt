package io.github.mataku.nikol.mod

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The steps of "Your first mod" in docs/mods/README.md run as written, so the guide cannot drift from the API. */
class ModGuideTest {
  private val files = mutableMapOf<String, String>()
  private val host = object : ModHost {
    override fun readTextFile(path: String): String? = files[path]

    override fun listFolder(path: String): String? = null

    override fun watchFolder(path: String) {}

    override fun timerAfter(millis: Long, id: String) {}

    override fun run(name: String, argsJson: String) {}

    override fun exec(argsJson: String) {
      execs += argsJson
    }
  }
  private val execs = mutableListOf<String>()
  private val engines = mutableListOf<QuickJsEngine>()

  @AfterTest
  fun close() = engines.forEach { it.close() }

  private val steps: List<String> by lazy {
    val guide = File("docs/mods/README.md").readText()
    val section = guide.substringAfter("## Your first mod").substringBefore("\n## ")
    Regex("```js\n(.*?)```", RegexOption.DOT_MATCHES_ALL).findAll(section).map { it.groupValues[1] }.toList()
  }

  // Steps after the first leave out the import line they share with it.
  private fun run(step: Int, message: String): ModTree {
    val source = steps[step].let { if ("from \"nikol\"" in it) it else "import { register, ui } from \"nikol\";\n$it" }
    val engine = QuickJsEngine(host).also { engines += it }
    assertIs<ModResult.Reply>(engine.load(source), "step ${step + 1}")
    return modTree(assertIs<ModResult.Reply>(engine.dispatch(message), "step ${step + 1}").json)
  }

  private val state = """{"workspaces":[{"id":1,"name":"nikol","active":true,"tabs":[{"id":1,"name":"fish","directory":"/src","active":true,"agents":[],"session":null}]}],"focused":true}"""

  @Test
  fun theGuideHasFourSteps() = assertEquals(4, steps.size)

  @Test
  fun step1ShowsText() = assertEquals(ModTree.Shown(ModNode.Text("Hello from a mod")), run(0, """{"start":true,"state":$state}"""))

  @Test
  fun step2CountsTabs() = assertEquals(ModTree.Shown(ModNode.Text("nikol: 1 tabs")), run(1, """{"start":true,"state":$state}"""))

  @Test
  fun step2ShowsNothingWithoutAWorkspace() = assertEquals(ModTree.Hidden, run(1, """{"start":true,"state":{"workspaces":[],"focused":true}}"""))

  @Test
  fun step3CountsAClick() {
    val tree = run(2, """{"event":{"name":"click","payload":{"id":"count"}},"state":$state}""")
    assertEquals(ModTree.Shown(ModNode.Button("count", listOf(ModNode.Text("Clicked 1 times")))), tree)
  }

  // The popup in "Run a program" asks for `date` and shows what it printed.
  @Test
  fun thePopupShowsWhatTheProgramPrinted() {
    val source = Regex("```js\n(.*?)```", RegexOption.DOT_MATCHES_ALL)
      .find(File("docs/mods/README.md").readText().substringAfter("### Run a program"))!!.groupValues[1]
    val engine = QuickJsEngine(host).also { engines += it }
    assertIs<ModResult.Reply>(engine.load(source))
    engine.dispatch("""{"start":true,"state":$state}""")
    assertEquals(listOf("""{"id":"date","program":"date","args":[],"timeout":null}"""), execs)
    val ended = """{"event":{"name":"exec","payload":{"id":"date","code":0,"stdout":"Sat Nov 28\n","stderr":"","truncated":false,"error":null}}}"""
    val tree = assertIs<ModTree.Shown>(modTree(assertIs<ModResult.Reply>(engine.dispatch(ended)).json)).node
    assertEquals(ModNode.Text("Sat Nov 28"), assertIs<ModNode.Column>(tree).children.first())
    engine.dispatch("""{"event":{"name":"key","payload":{"key":"r","shift":false,"cmd":false,"alt":false,"ctrl":false}}}""")
    assertEquals(2, execs.size)
  }

  @Test
  fun step4ShowsTheFileOnceItExists() {
    assertEquals(ModTree.Hidden, run(3, """{"start":true,"state":$state}"""))
    files["~/notes/today.txt"] = "hi"
    assertEquals(ModTree.Shown(ModNode.Text("hi")), run(3, """{"start":true,"state":$state}"""))
  }
}
