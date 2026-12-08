package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensSlot
import java.io.File
import java.nio.file.Files
import kotlin.io.path.readText
import kotlin.io.path.setLastModifiedTime
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.writeText
import java.nio.file.attribute.FileTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class BundledLensesTest {
  private val root = Files.createTempDirectory("nikol-bundled")

  @AfterTest
  fun cleanUp() {
    root.toFile().deleteRecursively()
  }

  @Test
  fun theFooterHeaderAndSidebarExamplesAreTheBundledOnes() {
    for (lens in listOf("footer", "header", "sidebar")) {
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
}
