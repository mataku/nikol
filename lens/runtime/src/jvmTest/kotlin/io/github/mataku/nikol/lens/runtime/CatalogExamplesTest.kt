package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import io.github.mataku.nikol.lens.core.LensSlot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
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
  private val folder = File("site/src/wasmJsMain/resources/examples")

  private val entries = Json.parseToJsonElement(folder.resolve("index.json").readText()).jsonArray.map { it.jsonObject }

  // An entry with "runs": false, such as ui.terminal, needs Nikol itself and has no example to run.
  private val runnable = entries.filter { it["runs"]?.jsonPrimitive?.booleanOrNull != false }

  private val ids: List<String> = runnable.map { it.getValue("id").jsonPrimitive.content }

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
    val all = entries.map { it.getValue("id").jsonPrimitive.content }
    assertEquals(all.size, all.toSet().size)
  }

  // The golden tests compare only the pictures there are, so a part without a scene would pass them unseen.
  @Test
  fun everyExampleHasItsGoldenPictures() {
    val pictures = File("lens/runtime/src/jvmTest/snapshots").list().orEmpty().toSet()
    val missing = ids.flatMap { id -> listOf("$id-default.png", "$id-light.png") }.filterNot { it in pictures }
    assertEquals(emptyList(), missing, "add a scene to LensComponentGoldenTest and record it: ./gradlew :lens:runtime:goldenTest -Proborazzi.test.record=true")
  }

  @Test
  fun everyExampleDrawsATree() {
    for (entry in runnable) {
      val id = entry.getValue("id").jsonPrimitive.content
      val slot = entry["slot"]?.jsonPrimitive?.content?.let { LensSlot.of(it) ?: error("$id: no slot \"$it\"") } ?: LensSlot.RIGHT
      val engine = QuickJsEngine(QuietHost, LensLimits(loadMillis = 10_000, callMillis = 2_000)).also { engines += it }
      val loaded = engine.load(folder.resolve("$id.js").readText())
      assertIs<LensResult.Reply>(loaded, "$id: ${(loaded as? LensResult.Failed)?.message}")
      val reply = engine.dispatch("""{"start":true,"state":{}}""")
      assertIs<LensResult.Reply>(reply, "$id: ${(reply as? LensResult.Failed)?.message}")
      assertIs<LensTree.Shown>(lensTree(reply.json, slot), "$id: ${lensTree(reply.json, slot)}")
    }
  }
}
