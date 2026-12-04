package io.github.mataku.nikol.mod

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

class BundledModsTest {
  private val root = Files.createTempDirectory("nikol-bundled")

  @AfterTest
  fun cleanUp() {
    root.toFile().deleteRecursively()
  }

  @Test
  fun theFooterAndSidebarExamplesAreTheBundledOnes() {
    for (mod in listOf("footer", "sidebar")) {
      for (name in BUNDLED_MODS.getValue(mod)) {
        assertEquals(File("mod/src/jvmMain/resources/mods/$mod/$name").readText(), File("examples/mods/$mod/$name").readText(), "$mod/$name")
      }
    }
  }

  @Test
  fun installingWritesEachFileAndLeavesAnUnchangedOneAlone() {
    installBundledMods(root)
    val main = root.resolve("footer/main.js")
    assertEquals(File("mod/src/jvmMain/resources/mods/footer/main.js").readText(), main.readText())
    main.setLastModifiedTime(FileTime.fromMillis(1_000))
    installBundledMods(root)
    assertEquals(1_000, main.getLastModifiedTime().toMillis())
    main.writeText("old")
    installBundledMods(root)
    assertEquals(File("mod/src/jvmMain/resources/mods/footer/main.js").readText(), main.readText())
  }

  @Test
  fun theFooterShowsTheBranchOfTheShownTabAndTheShortcuts() {
    val files = mapOf("/home/src/nikol/.git/HEAD" to "ref: refs/heads/develop\n")
    val clicked = mutableListOf<String>()
    val host = object : ModHost {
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
      assertIs<ModResult.Reply>(engine.load(File("mod/src/jvmMain/resources/mods/footer/main.js").readText()))
      val row = assertIs<ModNode.Row>(assertIs<ModTree.Shown>(modTree(assertIs<ModResult.Reply>(engine.dispatch("""{"start":true,"state":$state}""")).json)).node)
      val branch = assertIs<ModNode.Row>(row.children[0])
      assertEquals(ModNode.Icon("branch", size = 12, color = "dim"), branch.children[0])
      assertEquals("develop", assertIs<ModNode.Text>(branch.children[1]).text)
      assertEquals(ModNode.Fill, row.children[1])
      assertEquals(listOf("app.shortcuts.toggle", "tab.create", "app.settings.open"), row.children.drop(2).map { assertIs<ModNode.Button>(it).id })
      engine.dispatch("""{"event":{"name":"click","payload":{"id":"tab.create"}}}""")
      assertEquals(listOf("tab.create"), clicked)
    }
  }
}
