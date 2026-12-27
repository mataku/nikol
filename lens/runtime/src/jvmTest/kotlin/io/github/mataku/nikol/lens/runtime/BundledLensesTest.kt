package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensSlot
import io.github.mataku.nikol.lens.core.SHIPPED_POPUPS
import io.github.mataku.nikol.lens.core.lensManifest
import java.io.File
import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.io.path.readText
import kotlin.io.path.setLastModifiedTime
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.writeText
import java.nio.file.attribute.FileTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

class BundledLensesTest {
  private val root = Files.createTempDirectory("nikol-bundled")

  @AfterTest
  fun cleanUp() {
    root.deleteRecursively()
  }

  @Test
  fun theExamplesOfNikolsOwnLensesAreTheBundledOnes() {
    for (lens in BUNDLED_LENSES.keys) {
      for (name in BUNDLED_LENSES.getValue(lens)) {
        assertEquals(File("lens/runtime/src/jvmMain/resources/lenses/$lens/$name").readText(), File("examples/lenses/$lens/$name").readText(), "$lens/$name")
      }
    }
  }

  @Test
  fun installingWritesEachFileAndLeavesAnUnchangedOneAlone() {
    installBundledLenses(root)
    val main = root.resolve("footer/main.js")
    assertEquals(File("lens/runtime/src/jvmMain/resources/lenses/footer/main.js").readText(), main.readText())
    main.setLastModifiedTime(FileTime.fromMillis(1_000))
    installBundledLenses(root)
    assertEquals(1_000, main.getLastModifiedTime().toMillis())
    main.writeText("old")
    installBundledLenses(root)
    assertEquals(File("lens/runtime/src/jvmMain/resources/lenses/footer/main.js").readText(), main.readText())
  }

  @Test
  fun exportingCopiesTheLensAsTheAppShipsItIntoTheLensesFolder() {
    val lenses = root.resolve("config/lenses")
    assertEquals(emptyMap(), bundledLensCopies(lenses))
    assertEquals(null, exportBundledLens("sidebar", lenses))
    for (name in BUNDLED_LENSES.getValue("sidebar")) {
      assertEquals(File("lens/runtime/src/jvmMain/resources/lenses/sidebar/$name").readText(), lenses.resolve("sidebar/$name").readText(), name)
    }
    assertEquals(mapOf("sidebar" to LensCopy.FOLDER), bundledLensCopies(lenses))
    assertEquals(listOf("lenses"), Files.list(lenses.parent).use { entries -> entries.map { it.fileName.toString() }.toList() })
  }

  @Test
  fun exportingNeverReplacesWhatIsAlreadyThere() {
    val lenses = root.resolve("lenses")
    Files.createDirectories(lenses.resolve("footer"))
    lenses.resolve("footer/main.js").writeText("mine")
    lenses.resolve("header").writeText("a file")
    Files.createSymbolicLink(lenses.resolve("sidebar"), root.resolve("gone"))
    assertEquals("${lenses.resolve("footer")} is already there", exportBundledLens("footer", lenses))
    assertEquals("${lenses.resolve("header")} is already there", exportBundledLens("header", lenses))
    assertEquals("${lenses.resolve("sidebar")} is already there", exportBundledLens("sidebar", lenses))
    assertEquals("mine", lenses.resolve("footer/main.js").readText())
    assertEquals("a file", lenses.resolve("header").readText())
    assertEquals(false, Files.exists(root.resolve("gone")))
    assertEquals(mapOf("footer" to LensCopy.FOLDER, "header" to LensCopy.NOT_A_FOLDER, "sidebar" to LensCopy.NOT_A_FOLDER), bundledLensCopies(lenses))
  }

  @Test
  fun exportingWritesThroughALensesFolderThatIsALink() {
    val dotfiles = Files.createDirectories(root.resolve("dotfiles/lenses"))
    val lenses = Files.createSymbolicLink(Files.createDirectories(root.resolve("config")).resolve("lenses"), dotfiles)
    assertEquals(null, exportBundledLens("header", lenses))
    assertEquals(File("lens/runtime/src/jvmMain/resources/lenses/header/main.js").readText(), dotfiles.resolve("header/main.js").readText())
    assertEquals(listOf("lenses"), Files.list(dotfiles.parent).use { entries -> entries.map { it.fileName.toString() }.toList() })
  }

  @Test
  fun exportingTakesOnlyALensNikolShips() {
    val lenses = root.resolve("lenses")
    assertEquals("Nikol has no lens of its own named ../../evil", exportBundledLens("../../evil", lenses))
    assertEquals("Nikol has no lens of its own named hello", exportBundledLens("hello", lenses))
    assertEquals(false, Files.exists(lenses))
  }

  @Test
  fun theFooterShowsTheBranchOfTheShownTabAndTheShortcuts() {
    val files = mapOf("/home/src/nikol/.git/HEAD" to "ref: refs/heads/develop\n")
    val clicked = mutableListOf<String>()
    val host = object : LensHost {
      override fun readTextFile(path: String): String? = files[path]

      override fun listFolder(path: String): String? = null

      override fun watchFolder(path: String) {}

      override fun timerAfter(millis: Long, id: String) {}

      override fun run(name: String, argsJson: String) {
        clicked += name
      }
    }
    val state = """{"workspaces":[{"id":1,"name":"nikol","active":true,"tabs":[
      {"id":1,"name":"fish","directory":"/home/src/nikol/src","active":true,"session":null,"agents":[]}]}],"focused":true,
      "keys":[{"command":"app.shortcuts.toggle","description":"Show shortcuts","key":"⌘/"},{"command":"tab.create","description":"New tab","key":"⌘T"},
      {"command":"app.settings.open","description":"Settings","key":"⌘,"}]}"""
    QuickJsEngine(host).use { engine ->
      assertIs<LensResult.Reply>(engine.load(File("lens/runtime/src/jvmMain/resources/lenses/footer/main.js").readText()))
      val row = assertIs<LensNode.Row>(assertIs<LensTree.Shown>(lensTree(assertIs<LensResult.Reply>(engine.dispatch("""{"start":true,"state":$state}""")).json)).node)
      val branch = assertIs<LensNode.Row>(row.children[0])
      assertEquals(LensNode.Icon("branch", size = 12, color = "dim"), branch.children[0])
      assertEquals("develop", assertIs<LensNode.Text>(branch.children[1]).text)
      assertEquals(LensNode.Fill, row.children[1])
      assertEquals(listOf("app.shortcuts.toggle", "tab.create", "app.settings.open"), row.children.drop(2).map { assertIs<LensNode.Button>(it).id })
      engine.dispatch("""{"event":{"name":"click","payload":{"id":"tab.create"}}}""")
      assertEquals(listOf("tab.create"), clicked)
    }
  }

  @Test
  fun theHeaderPlacesAButtonForEveryItemInTheOrderGiven() {
    val host = object : LensHost {
      override fun readTextFile(path: String): String? = null

      override fun listFolder(path: String): String? = null

      override fun watchFolder(path: String) {}

      override fun timerAfter(millis: Long, id: String) {}

      override fun run(name: String, argsJson: String) {}
    }
    val state = """{"workspaces":[],"focused":true,"header":{"items":[
      {"id":"inbox","name":"Inbox","kind":"side"},{"id":"containers","name":"Containers","kind":"popup"},{"id":"scheduler","name":"Scheduler","kind":"scheduler"}]}}"""
    QuickJsEngine(host).use { engine ->
      assertIs<LensResult.Reply>(engine.load(File("lens/runtime/src/jvmMain/resources/lenses/header/main.js").readText()))
      val reply = assertIs<LensResult.Reply>(engine.dispatch("""{"start":true,"state":$state}""")).json
      val row = assertIs<LensNode.Row>(assertIs<LensTree.Shown>(lensTree(reply, LensSlot.HEADER)).node)
      assertEquals(listOf("inbox", "containers", "scheduler"), row.children.map { assertIs<LensNode.HeaderButton>(it).id })
    }
  }

  private val silent = object : LensHost {
    override fun readTextFile(path: String): String? = if (path == "/home/src/nikol/.git/HEAD") "ref: refs/heads/develop\n" else null

    override fun listFolder(path: String): String? = null

    override fun watchFolder(path: String) {}

    override fun timerAfter(millis: Long, id: String) {}

    override fun run(name: String, argsJson: String) {}
  }

  private val textParts = setOf("text", "age", "textField", "headerButton", "item")

  private fun partsWithoutFontSize(element: JsonElement, into: MutableList<String> = mutableListOf()): List<String> {
    when (element) {
      is JsonObject -> {
        val type = (element["type"] as? JsonPrimitive)?.content
        if (type in textParts && (element["fontSize"] as? JsonPrimitive)?.intOrNull == null) into += element.toString().take(120)
        element.values.forEach { partsWithoutFontSize(it, into) }
      }
      is JsonArray -> element.forEach { partsWithoutFontSize(it, into) }
      else -> Unit
    }
    return into
  }

  private fun textPartsOf(element: JsonElement): Int = when (element) {
    is JsonObject -> (if ((element["type"] as? JsonPrimitive)?.content in textParts) 1 else 0) + element.values.sumOf(::textPartsOf)
    is JsonArray -> element.sumOf(::textPartsOf)
    else -> 0
  }

  private fun trees(lens: String, vararg messages: String): List<JsonElement> = QuickJsEngine(silent).use { engine ->
    assertIs<LensResult.Reply>(engine.load(File("lens/runtime/src/jvmMain/resources/lenses/$lens/main.js").readText()))
    messages.map { Json.parseToJsonElement(assertIs<LensResult.Reply>(engine.dispatch(it)).json) }
  }

  // A copy the user exports is where they change the sizes, so a text left to a style's size would be one they cannot find there.
  @Test
  fun everyTextOfTheBundledLensesNamesItsFontSize() {
    fun sidebarState(layout: String) = """{"workspaces":[{"id":1,"name":"nikol","active":true,"tabs":[
      {"id":1,"name":"claude","app":"claude","directory":"/home/src/nikol","active":true,"shown":true,"startedBy":null,"idleWorkers":1,"session":null,
       "agents":[{"app":"claude","name":"claude","status":"done","message":"Finished","since":1000,"children":[{"app":"claude","name":"sub","status":"working","message":"","since":null,"children":[]}]}]},
      {"id":2,"name":"worker","app":"codex","directory":"/home/src/nikol","active":false,"shown":false,"startedBy":1,"idleWorkers":0,"session":null,"agents":[]}]}],
      "focused":true,"sidebar":{"layout":"$layout"},
      "keys":[{"command":"tab.create","description":"New tab","key":"⌘T"}],
      "header":{"items":[{"id":"inbox","name":"Inbox","kind":"side"}]}}"""
    val rename = """{"event":{"name":"menu","payload":{"id":"workspace:1","item":"rename"}},"state":${sidebarState("split")}}"""
    val drawn = mapOf(
      "sidebar" to trees("sidebar", """{"start":true,"state":${sidebarState("split")}}""", """{"state":${sidebarState("nested")}}""", rename),
      "footer" to trees("footer", """{"start":true,"state":${sidebarState("split")}}"""),
      "projects" to trees("projects", """{"start":true,"state":{"projects":[{"id":"a","title":"Ruby","description":"Upgrade","done":false,"workspace":1}]}}""", """{"state":{"projects":[]}}"""),
      "header" to trees("header", """{"start":true,"state":${sidebarState("split")}}"""),
    )
    for ((lens, replies) in drawn) {
      replies.forEach { assertEquals(emptyList(), partsWithoutFontSize(it), lens) }
      assertTrue(replies.sumOf(::textPartsOf) > 0, "$lens drew no text")
    }
    assertTrue(drawn.getValue("sidebar").any { """"type":"textField"""" in it.toString() }, "the rename field was not drawn")
    assertTrue(drawn.getValue("sidebar").any { """"type":"age"""" in it.toString() }, "no age was drawn")
  }

  @Test
  fun theSettingsLintIsToldOfEveryPopupNikolShips() {
    val popups = BUNDLED_LENSES.keys.mapNotNull { id -> lensManifest(shippedLensFile(id, "manifest.json")!!, id)?.takeIf { it.popup != null }?.let { id to it.name } }
    assertEquals(SHIPPED_POPUPS, popups.toMap())
  }
}
