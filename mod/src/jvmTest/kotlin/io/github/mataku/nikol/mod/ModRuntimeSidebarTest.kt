package io.github.mataku.nikol.mod

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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

class ModRuntimeSidebarTest {
  private val root: Path = Files.createTempDirectory("nikol-mod-sidebar")
  private val home: Path = root.resolve("home").createDirectories()
  private val mods: Path = root.resolve("mods").createDirectories()
  private val bundled: Path = root.resolve("bundled").createDirectories()
  private val states = MutableStateFlow(ModState(emptyList(), focused = true))
  private val logged = mutableListOf<String>()
  private val userCommands = mutableListOf<Pair<String, String>>()
  private val commands = mutableListOf<Pair<String, String>>()
  private val sidebar = ModRuntime(
    mods,
    ModFiles(home),
    states,
    { name, args -> synchronized(commands) { commands += name to args } },
    limits = ModLimits(callMillis = 300),
    log = { synchronized(logged) { logged += it } },
    slot = ModSlot.SIDEBAR,
    bundledDir = bundled,
    runUserCommand = { name, args, _ -> synchronized(userCommands) { userCommands += name to args } },
  )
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

  private fun sidebarMod(folder: Path, source: String, manifest: String = """{ "name": "Mine", "slot": "sidebar" }""") {
    write(folder.resolve("manifest.json"), manifest)
    write(folder.resolve("main.js"), source)
  }

  private fun drawing(text: String) = """nikol.register({ render() { return nikol.ui.text("$text"); } });"""

  private fun awaitPanel(predicate: (ModPanel?) -> Boolean): ModPanel? = try {
    runBlocking { withTimeout(10_000) { sidebar.panel.first(predicate) } }
  } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
    throw AssertionError("panel stayed ${sidebar.panel.value}; logged ${synchronized(logged) { logged.toList() }}", e)
  }

  private fun ModPanel?.text(): String? = (this?.tree as? ModNode.Text)?.text

  // The folders are watched only once a check ends, which is after the mod draws: a file written before that would go unseen.
  private fun awaitChecked() = runBlocking { withTimeout(10_000) { while (sidebar.checks == 0) kotlinx.coroutines.delay(10) } }

  // Without a sidebar the user could not reach their workspaces, so nikol's own one takes over and says why.
  @Test
  fun aSidebarModThatFailsToLoadGivesWayToTheBundledOne() {
    sidebarMod(bundled.resolve("sidebar"), drawing("bundled"), """{ "slot": "sidebar" }""")
    sidebarMod(mods.resolve("sidebar"), "throw new Error('broken');")
    sidebar.start()
    val panel = awaitPanel { it.text() == "bundled" && it?.error != null }
    assertTrue(panel?.error.orEmpty().startsWith("Your sidebar mod failed, so nikol shows its own:"), panel?.error)
  }

  @Test
  fun theUsersSidebarRunsAgainOnceItsFilesAreFixed() {
    sidebarMod(bundled.resolve("sidebar"), drawing("bundled"), """{ "slot": "sidebar" }""")
    sidebarMod(mods.resolve("sidebar"), "throw new Error('broken');")
    sidebar.start()
    awaitPanel { it.text() == "bundled" }
    awaitChecked()
    write(mods.resolve("sidebar/main.js"), drawing("mine"))
    assertNull(awaitPanel { it.text() == "mine" }?.error)
  }

  // A fix that is still broken keeps the bundled sidebar, rather than leaving the column empty between tries.
  @Test
  fun aStillBrokenSaveKeepsTheBundledSidebarShowing() {
    sidebarMod(bundled.resolve("sidebar"), drawing("bundled"), """{ "slot": "sidebar" }""")
    sidebarMod(mods.resolve("sidebar"), "throw new Error('broken');")
    sidebar.start()
    awaitPanel { it.text() == "bundled" }
    awaitChecked()
    val panels = mutableListOf<ModPanel?>()
    val watching = Thread { runBlocking { withTimeout(3_000) { sidebar.panel.collect { synchronized(panels) { panels += it } } } } }.apply { isDaemon = true; start() }
    write(mods.resolve("sidebar/main.js"), "throw new Error('still broken');")
    awaitPanel { it?.error.orEmpty().contains("still broken") }
    assertTrue(synchronized(panels) { panels.all { it.text() == "bundled" } }, "$panels")
    watching.interrupt()
  }

  @Test
  fun aSidebarModStoppedForTakingTooLongGivesWayToTheBundledOne() {
    sidebarMod(bundled.resolve("sidebar"), drawing("bundled"), """{ "slot": "sidebar" }""")
    sidebarMod(
      mods.resolve("sidebar"),
      """nikol.register({ event(name) { if (name === "click") while (true) {} }, render() { return nikol.ui.text("mine"); } });""",
    )
    sidebar.start()
    awaitPanel { it.text() == "mine" }
    sidebar.click("x")
    awaitPanel { it.text() == "bundled" && it?.error != null }
  }

  @Test
  fun aDisabledSidebarFolderLeavesNoSidebar() {
    sidebarMod(bundled.resolve("sidebar"), drawing("bundled"), """{ "slot": "sidebar" }""")
    write(mods.resolve("sidebar/manifest.json"), """{ "slot": "sidebar", "enabled": false }""")
    sidebar.start()
    runBlocking { withTimeout(10_000) { sidebar.present.first { !it } } }
    assertNull(sidebar.panel.value)
  }

  @Test
  fun theLayoutIsTheOneTheRunningSidebarsManifestAsksFor() {
    sidebarMod(bundled.resolve("sidebar"), drawing("bundled"), """{ "slot": "sidebar" }""")
    sidebarMod(
      mods.resolve("sidebar"),
      """nikol.register({ event(name) { if (name === "click") while (true) {} }, render() { return nikol.ui.text("mine"); } });""",
      """{ "slot": "sidebar", "sidebar": { "layout": "nested" } }""",
    )
    sidebar.start()
    awaitPanel { it.text() == "mine" }
    assertEquals(ModLayout("nested", "sidebar"), sidebar.layout.value)
    sidebar.click("x")
    awaitPanel { it.text() == "bundled" }
    runBlocking { withTimeout(10_000) { sidebar.layout.first { it == null } } }
  }

  // Renames a workspace with a field shown only after a click, as the bundled sidebar's Rename does.
  private val renaming = """
    let editing = false;
    nikol.register({
      event(name, payload) {
        if (name === "click") editing = true;
        if (name === "submit") nikol.run("workspace.rename", { id: 1, name: payload.text });
      },
      render() { return editing ? nikol.ui.textField("rename:1", "work") : nikol.ui.text("work"); },
    });
  """

  @Test
  fun aTextFieldShowsInTheSidebarAndItsSubmitIsTheUsers() {
    sidebarMod(mods.resolve("sidebar"), renaming)
    sidebar.start()
    awaitPanel { it.text() == "work" }
    sidebar.click("workspace:1")
    awaitPanel { it?.tree is ModNode.TextField }
    sidebar.submit("rename:1", "dev", byUser = true)
    runBlocking { withTimeout(10_000) { while (synchronized(userCommands) { userCommands.isEmpty() }) kotlinx.coroutines.delay(10) } }
    assertEquals(listOf("workspace.rename" to """{"id":1,"name":"dev"}"""), synchronized(userCommands) { userCommands.toList() })
  }

  // A field takes the keyboard from the terminal, so a mod may show one only when the user asked, not from a timer while the user types into a shell.
  @Test
  fun aTextFieldShowsOnlyInAnswerToTheUser() {
    sidebarMod(mods.resolve("sidebar"), """nikol.register({ render() { return nikol.ui.textField("rename:1", "work"); } });""")
    sidebar.start()
    val panel = awaitPanel { it?.error != null }
    assertTrue(panel?.tree !is ModNode.TextField, "$panel")
  }

  @Test
  fun aShownFieldStaysWhileTheStateChanges() {
    sidebarMod(mods.resolve("sidebar"), renaming)
    sidebar.start()
    awaitPanel { it.text() == "work" }
    sidebar.click("workspace:1")
    awaitPanel { it?.tree is ModNode.TextField }
    states.value = ModState(emptyList(), focused = false)
    // A StateFlow takes distinctUntilChanged and conflate without a coroutine of their own, so its new value is queued before this call's job.
    sidebar.awaitQueued()
    assertTrue(sidebar.panel.value?.tree is ModNode.TextField, "${sidebar.panel.value}")
    assertNull(sidebar.panel.value?.error)
  }

  // A field that went away with the tree was not ended by the user, so its text may not close or rename anything.
  @Test
  fun aFieldEndedWithoutTheUserSubmitsWithoutTheUsersRights() {
    sidebarMod(mods.resolve("sidebar"), renaming)
    sidebar.start()
    awaitPanel { it.text() == "work" }
    sidebar.click("workspace:1")
    awaitPanel { it?.tree is ModNode.TextField }
    sidebar.submit("rename:1", "dev", byUser = false)
    runBlocking { withTimeout(10_000) { while (synchronized(commands) { commands.isEmpty() }) kotlinx.coroutines.delay(10) } }
    assertEquals(emptyList(), synchronized(userCommands) { userCommands.toList() })
  }

  // Taking the field out of the tree moves the keyboard away too, which the view reports as the user leaving it.
  @Test
  fun aSubmitForAFieldNoLongerShownIsNotTheUsers() {
    sidebarMod(mods.resolve("sidebar"), renaming)
    sidebar.start()
    awaitPanel { it.text() == "work" }
    sidebar.submit("rename:1", "dev", byUser = true)
    runBlocking { withTimeout(10_000) { while (synchronized(commands) { commands.isEmpty() }) kotlinx.coroutines.delay(10) } }
    assertEquals(emptyList(), synchronized(userCommands) { userCommands.toList() })
  }

  @Test
  fun aSidebarShowsWhileAModHoldsTheSlot() {
    sidebarMod(bundled.resolve("sidebar"), drawing("bundled"), """{ "slot": "sidebar" }""")
    sidebar.start()
    awaitChecked()
    awaitPanel { it.text() == "bundled" }
    assertTrue(sidebar.present.value)
    assertFalse(logged.any { it.contains("failed") }, "$logged")
  }
}
