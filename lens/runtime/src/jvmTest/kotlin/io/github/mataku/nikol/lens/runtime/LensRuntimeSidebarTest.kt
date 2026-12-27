package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import io.github.mataku.nikol.lens.core.LensSlot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LensRuntimeSidebarTest {
  private val root: Path = Files.createTempDirectory("nikol-lens-sidebar")
  private val home: Path = root.resolve("home").createDirectories()
  private val lenses: Path = root.resolve("lenses").createDirectories()
  private val bundled: Path = root.resolve("bundled").createDirectories()
  private val stateFlow = MutableStateFlow(LensState(emptyList(), focused = true))
  private val states = stateFlow.map(::SharedLensState)
  private val logged = mutableListOf<String>()
  private val userCommands = mutableListOf<Pair<String, String>>()
  private val commands = mutableListOf<Pair<String, String>>()
  private val changes = Changes()
  private val sidebar = LensRuntime(
    lenses,
    LensFiles(home),
    states,
    { name, args ->
      synchronized(commands) { commands += name to args }
      changes.changed()
    },
    limits = LensLimits(callMillis = 300),
    log = { synchronized(logged) { logged += it } },
    slot = LensSlot.SIDEBAR,
    bundledDir = bundled,
    runUserCommand = { name, args, _ ->
      synchronized(userCommands) { userCommands += name to args }
      changes.changed()
    },
  ).also { it.afterCheck = changes::changed }
  private var tick = 1_000_000L

  @AfterTest
  fun cleanUp() {
    sidebar.close()
    root.toFile().deleteRecursively()
  }

  // File times are set by hand: two writes in the same millisecond would look like no change.
  private fun write(file: Path, text: String) {
    file.parent.createDirectories()
    file.writeText(text)
    Files.setLastModifiedTime(file, FileTime.fromMillis(tick++ * 1000))
  }

  private fun sidebarLens(folder: Path, source: String, manifest: String = """{ "name": "Mine", "slot": "sidebar" }""") {
    write(folder.resolve("manifest.json"), manifest)
    write(folder.resolve("main.js"), source)
  }

  private fun drawing(text: String) = """nikol.register({ render() { return nikol.ui.text("$text"); } });"""

  private fun awaitPanel(predicate: (LensPanel?) -> Boolean): LensPanel? = try {
    runBlocking { withTimeout(10_000) { sidebar.panel.first(predicate) } }
  } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
    throw AssertionError("panel stayed ${sidebar.panel.value}; logged ${synchronized(logged) { logged.toList() }}", e)
  }

  private fun LensPanel?.text(): String? = when (val tree = this?.tree) {
    is LensNode.Text -> tree.text
    is LensNode.Button -> (tree.children.singleOrNull() as? LensNode.Text)?.text
    else -> null
  }

  // The folders are watched only once a check ends, which is after the lens draws: a file written before that would go unseen.
  private fun awaitChecked() = changes.await { sidebar.checks != 0 }

  // Without a sidebar the user could not reach their workspaces, so nikol's own one takes over and says why.
  @Test
  fun aSidebarLensThatFailsToLoadGivesWayToTheBundledOne() {
    sidebarLens(bundled.resolve("sidebar"), drawing("bundled"), """{ "slot": "sidebar" }""")
    sidebarLens(lenses.resolve("sidebar"), "throw new Error('broken');")
    sidebar.start()
    val panel = awaitPanel { it.text() == "bundled" && it?.error != null }
    assertTrue(panel?.error.orEmpty().startsWith("Your sidebar lens failed, so Nikol shows its own:"), panel?.error)
  }

  @Test
  fun theUsersSidebarRunsAgainOnceItsFilesAreFixed() {
    sidebarLens(bundled.resolve("sidebar"), drawing("bundled"), """{ "slot": "sidebar" }""")
    sidebarLens(lenses.resolve("sidebar"), "throw new Error('broken');")
    sidebar.start()
    awaitPanel { it.text() == "bundled" }
    awaitChecked()
    write(lenses.resolve("sidebar/main.js"), drawing("mine"))
    assertNull(awaitPanel { it.text() == "mine" }?.error)
  }

  // A fix that is still broken keeps the bundled sidebar, rather than leaving the column empty between tries.
  @Test
  fun aStillBrokenSaveKeepsTheBundledSidebarShowing() {
    sidebarLens(bundled.resolve("sidebar"), drawing("bundled"), """{ "slot": "sidebar" }""")
    sidebarLens(lenses.resolve("sidebar"), "throw new Error('broken');")
    sidebar.start()
    awaitPanel { it.text() == "bundled" }
    awaitChecked()
    val panels = mutableListOf<LensPanel?>()
    val watching = Thread { runBlocking { withTimeout(3_000) { sidebar.panel.collect { synchronized(panels) { panels += it } } } } }.apply { isDaemon = true; start() }
    write(lenses.resolve("sidebar/main.js"), "throw new Error('still broken');")
    awaitPanel { it?.error.orEmpty().contains("still broken") }
    val seen = synchronized(panels) { panels.toList() }
    assertTrue(seen.all { it.text() == "bundled" }, "$seen")
    watching.interrupt()
  }

  @Test
  fun aSidebarLensStoppedForTakingTooLongGivesWayToTheBundledOne() {
    sidebarLens(bundled.resolve("sidebar"), drawing("bundled"), """{ "slot": "sidebar" }""")
    sidebarLens(
      lenses.resolve("sidebar"),
      """nikol.register({ render() { return nikol.ui.button("x", [nikol.ui.text("mine")], { onClick: () => { while (true) {} } }); } });""",
    )
    sidebar.start()
    awaitPanel { it.text() == "mine" }
    sidebar.click("x")
    awaitPanel { it.text() == "bundled" && it?.error != null }
  }

  @Test
  fun aDisabledSidebarFolderLeavesNoSidebar() {
    sidebarLens(bundled.resolve("sidebar"), drawing("bundled"), """{ "slot": "sidebar" }""")
    write(lenses.resolve("sidebar/manifest.json"), """{ "slot": "sidebar", "enabled": false }""")
    sidebar.start()
    runBlocking { withTimeout(10_000) { sidebar.present.first { !it } } }
    assertNull(sidebar.panel.value)
  }

  @Test
  fun theLayoutIsTheOneTheRunningSidebarsManifestAsksFor() {
    sidebarLens(bundled.resolve("sidebar"), drawing("bundled"), """{ "slot": "sidebar" }""")
    sidebarLens(
      lenses.resolve("sidebar"),
      """nikol.register({ render() { return nikol.ui.button("x", [nikol.ui.text("mine")], { onClick: () => { while (true) {} } }); } });""",
      """{ "slot": "sidebar", "sidebar": { "layout": "nested" } }""",
    )
    sidebar.start()
    awaitPanel { it.text() == "mine" }
    assertEquals(LensLayout("nested", "sidebar"), sidebar.layout.value)
    sidebar.click("x")
    awaitPanel { it.text() == "bundled" }
    runBlocking { withTimeout(10_000) { sidebar.layout.first { it == null } } }
  }

  // Renames a workspace with a field shown only after a click, as the bundled sidebar's Rename does.
  private val renaming = """
    let editing = false;
    nikol.register({
      render() {
        if (!editing) return nikol.ui.button("workspace:1", [nikol.ui.text("work")], { onClick: () => { editing = true; } });
        return nikol.ui.textField("rename:1", "work", { onSubmit: (payload) => nikol.run("workspace.rename", { id: 1, name: payload.text }) });
      },
    });
  """

  @Test
  fun aTextFieldShowsInTheSidebarAndItsSubmitIsTheUsers() {
    sidebarLens(lenses.resolve("sidebar"), renaming)
    sidebar.start()
    awaitPanel { it.text() == "work" }
    sidebar.click("workspace:1")
    awaitPanel { it?.tree is LensNode.TextField }
    sidebar.submit("rename:1", "dev", byUser = true)
    changes.await { synchronized(userCommands) { userCommands.isNotEmpty() } }
    assertEquals(listOf("workspace.rename" to """{"id":1,"name":"dev"}"""), synchronized(userCommands) { userCommands.toList() })
  }

  // A field takes the keyboard from the terminal, so a lens may show one only when the user asked, not from a timer while the user types into a shell.
  @Test
  fun aTextFieldShowsOnlyInAnswerToTheUser() {
    sidebarLens(lenses.resolve("sidebar"), """nikol.register({ render() { return nikol.ui.textField("rename:1", "work"); } });""")
    sidebar.start()
    val panel = awaitPanel { it?.error != null }
    assertTrue(panel?.tree !is LensNode.TextField, "$panel")
  }

  @Test
  fun aShownFieldStaysWhileTheStateChanges() {
    sidebarLens(lenses.resolve("sidebar"), renaming)
    sidebar.start()
    awaitPanel { it.text() == "work" }
    sidebar.click("workspace:1")
    awaitPanel { it?.tree is LensNode.TextField }
    stateFlow.value = LensState(emptyList(), focused = false)
    // A StateFlow takes distinctUntilChanged and conflate without a coroutine of their own, so its new value is queued before this call's job.
    sidebar.awaitQueued()
    assertTrue(sidebar.panel.value?.tree is LensNode.TextField, "${sidebar.panel.value}")
    assertNull(sidebar.panel.value?.error)
  }

  // A field that went away with the tree was not ended by the user, so its text may not close or rename anything.
  @Test
  fun aFieldEndedWithoutTheUserSubmitsWithoutTheUsersRights() {
    sidebarLens(lenses.resolve("sidebar"), renaming)
    sidebar.start()
    awaitPanel { it.text() == "work" }
    sidebar.click("workspace:1")
    awaitPanel { it?.tree is LensNode.TextField }
    sidebar.submit("rename:1", "dev", byUser = false)
    changes.await { synchronized(commands) { commands.isNotEmpty() } }
    assertEquals(emptyList(), synchronized(userCommands) { userCommands.toList() })
  }

  // Taking the field out of the tree moves the keyboard away too, which the view reports as the user leaving it.
  @Test
  fun aSubmitForAFieldNoLongerShownIsNotTheUsers() {
    sidebarLens(lenses.resolve("sidebar"), renaming)
    sidebar.start()
    awaitPanel { it.text() == "work" }
    sidebar.submit("rename:1", "dev", byUser = true)
    // Events reach the lens in order, so once the click after it has shown the field, the submit has been handled: no part had the field's id, and nothing ran for it.
    sidebar.click("workspace:1")
    awaitPanel { it?.tree is LensNode.TextField }
    assertEquals(emptyList(), synchronized(userCommands) { userCommands.toList() })
    assertEquals(emptyList(), synchronized(commands) { commands.toList() })
    assertEquals(emptyList(), synchronized(logged) { logged.toList() })
  }

  @Test
  fun aSidebarShowsWhileALensHoldsTheSlot() {
    sidebarLens(bundled.resolve("sidebar"), drawing("bundled"), """{ "slot": "sidebar" }""")
    sidebar.start()
    awaitChecked()
    awaitPanel { it.text() == "bundled" }
    assertTrue(sidebar.present.value)
    assertFalse(logged.any { it.contains("failed") }, "$logged")
  }
}
