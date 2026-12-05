package io.github.mataku.nikol.lens

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The steps of "Your first lens" in docs/lenses/README.md run as written, so the guide cannot drift from the API. */
class LensGuideTest {
  private val files = mutableMapOf<String, String>()
  private val host = object : LensHost {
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
    val guide = File("docs/lenses/README.md").readText()
    val section = guide.substringAfter("## Your first lens").substringBefore("\n## ")
    Regex("```js\n(.*?)```", RegexOption.DOT_MATCHES_ALL).findAll(section).map { it.groupValues[1] }.toList()
  }

  // Steps after the first leave out the import line they share with it.
  private fun run(step: Int, message: String): LensTree {
    val source = steps[step].let { if ("from \"nikol\"" in it) it else "import { register, ui } from \"nikol\";\n$it" }
    val engine = QuickJsEngine(host).also { engines += it }
    assertIs<LensResult.Reply>(engine.load(source), "step ${step + 1}")
    return lensTree(assertIs<LensResult.Reply>(engine.dispatch(message), "step ${step + 1}").json)
  }

  private val state = """{"workspaces":[{"id":1,"name":"nikol","active":true,"tabs":[{"id":1,"name":"fish","directory":"/src","active":true,"agents":[],"session":null}]}],"focused":true}"""

  @Test
  fun theGuideHasFourSteps() = assertEquals(4, steps.size)

  @Test
  fun step1ShowsText() = assertEquals(LensTree.Shown(LensNode.Text("Hello from a lens")), run(0, """{"start":true,"state":$state}"""))

  @Test
  fun step2CountsTabs() = assertEquals(LensTree.Shown(LensNode.Text("nikol: 1 tabs")), run(1, """{"start":true,"state":$state}"""))

  @Test
  fun step2ShowsNothingWithoutAWorkspace() = assertEquals(LensTree.Hidden, run(1, """{"start":true,"state":{"workspaces":[],"focused":true}}"""))

  @Test
  fun step3CountsAClick() {
    val tree = run(2, """{"event":{"name":"click","payload":{"id":"count"}},"state":$state}""")
    assertEquals(LensTree.Shown(LensNode.Button("count", listOf(LensNode.Text("Clicked 1 times")))), tree)
  }

  // The popup in "Run a program" asks for `date` and shows what it printed.
  @Test
  fun thePopupShowsWhatTheProgramPrinted() {
    val source = Regex("```js\n(.*?)```", RegexOption.DOT_MATCHES_ALL)
      .find(File("docs/lenses/README.md").readText().substringAfter("### Run a program"))!!.groupValues[1]
    val engine = QuickJsEngine(host).also { engines += it }
    assertIs<LensResult.Reply>(engine.load(source))
    engine.dispatch("""{"start":true,"state":$state}""")
    assertEquals(listOf("""{"id":"date","program":"date","args":[],"timeout":null}"""), execs)
    val ended = """{"event":{"name":"exec","payload":{"id":"date","code":0,"stdout":"Sat Nov 28\n","stderr":"","truncated":false,"error":null}}}"""
    val tree = assertIs<LensTree.Shown>(lensTree(assertIs<LensResult.Reply>(engine.dispatch(ended)).json)).node
    assertEquals(LensNode.Text("Sat Nov 28"), assertIs<LensNode.Column>(tree).children.first())
    engine.dispatch("""{"event":{"name":"key","payload":{"key":"r","shift":false,"cmd":false,"alt":false,"ctrl":false}}}""")
    assertEquals(2, execs.size)
  }

  @Test
  fun step4ShowsTheFileOnceItExists() {
    assertEquals(LensTree.Hidden, run(3, """{"start":true,"state":$state}"""))
    files["~/notes/today.txt"] = "hi"
    assertEquals(LensTree.Shown(LensNode.Text("hi")), run(3, """{"start":true,"state":$state}"""))
  }
}
