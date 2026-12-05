package io.github.mataku.nikol.lens

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The catalog page's examples, which run in the browser, also load in nikol's engine and draw a tree nikol accepts. */
class CatalogExamplesTest {
  private val folder = File("catalog/src/wasmJsMain/resources/examples")

  private val ids: List<String> =
    Json.parseToJsonElement(folder.resolve("index.json").readText()).jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content }

  private object QuietHost : LensHost {
    override fun readTextFile(path: String): String? = null

    override fun listFolder(path: String): String? = null

    override fun watchFolder(path: String) = Unit

    override fun timerAfter(millis: Long, id: String) = Unit

    override fun run(name: String, argsJson: String) = Unit
  }

  private val engines = mutableListOf<QuickJsEngine>()

  @AfterTest
  fun closeEngines() {
    engines.forEach { it.close() }
  }

  @Test
  fun theIndexNamesEachExampleFileOnce() {
    val files = folder.listFiles { file -> file.extension == "js" }.orEmpty().map { it.nameWithoutExtension }.sorted()
    assertEquals(files, ids.sorted())
    assertEquals(ids.size, ids.toSet().size)
  }

  @Test
  fun everyExampleDrawsATree() {
    for (id in ids) {
      val engine = QuickJsEngine(QuietHost, LensLimits(loadMillis = 10_000, callMillis = 2_000)).also { engines += it }
      val loaded = engine.load(folder.resolve("$id.js").readText())
      assertIs<LensResult.Reply>(loaded, "$id: ${(loaded as? LensResult.Failed)?.message}")
      val reply = engine.dispatch("""{"start":true,"state":{}}""")
      assertIs<LensResult.Reply>(reply, "$id: ${(reply as? LensResult.Failed)?.message}")
      assertIs<LensTree.Shown>(lensTree(reply.json), "$id: ${lensTree(reply.json)}")
    }
  }
}
