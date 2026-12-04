package io.github.mataku.nikol.mod.app

import io.github.mataku.nikol.mod.ModButton
import io.github.mataku.nikol.mod.ModData
import io.github.mataku.nikol.mod.ModFiles
import io.github.mataku.nikol.mod.ModNode
import io.github.mataku.nikol.mod.ModRuntime
import io.github.mataku.nikol.mod.ModSlot
import io.github.mataku.nikol.mod.ModState
import io.github.mataku.nikol.mod.SideModView
import io.github.mataku.nikol.mod.SideMods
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
import kotlin.test.assertTrue

class ModSideTest {
  private val root: Path = Files.createTempDirectory("nikol-mod-side")
  private val home: Path = root.resolve("home").createDirectories()
  private val mods: Path = root.resolve("mods").createDirectories()
  private val logged = mutableListOf<String>()
  private val states = MutableStateFlow(ModState(emptyList(), focused = true))
  private val closing = mutableListOf<AutoCloseable>()
  private var tick = 1_000_000L

  private val shown = MutableStateFlow<String?>(null)
  private val terminals = ModTerminals().also { closing += it }

  private fun waitFor(condition: () -> Boolean) = runBlocking { withTimeout(10_000) { while (!condition()) kotlinx.coroutines.delay(10) } }

  private val selected = MutableStateFlow<String?>(null)
  private val shownSides = mutableListOf<Pair<String, String>>()
  private var sides: SideMods? = null

  private fun runtime(slot: ModSlot, only: String? = null): ModRuntime = ModRuntime(
    mods,
    ModFiles(home),
    states,
    { _, _ -> },
    log = { synchronized(logged) { logged += it } },
    slot = slot,
    only = only,
    data = ModData(root.resolve("mod-data")),
    shown = only?.let { id -> shown.map { it == id } },
    terminals = terminals,
    selected = if (slot == ModSlot.POPUP) selected else null,
    showSide = { id, props ->
      synchronized(shownSides) { shownSides += id to props }
      sides?.open(id, props)
      shown.value = id
    },
  ).also { closing += it }

  @AfterTest
  fun cleanUp() {
    closing.reversed().forEach { it.close() }
    root.toFile().deleteRecursively()
  }

  private fun write(file: Path, text: String) {
    file.parent.createDirectories()
    file.writeText(text)
    Files.setLastModifiedTime(file, FileTime.fromMillis(tick++ * 1000))
  }

  private fun mod(folder: String, manifest: String, source: String) {
    write(mods.resolve("$folder/manifest.json"), manifest)
    write(mods.resolve("$folder/main.js"), source)
  }

  // A write right after a load can land before the folder's watch has started, so it is repeated until the runtime sees it.
  private fun rewriteUntil(file: Path, text: String, seen: () -> Boolean) = runBlocking {
    withTimeout(10_000) {
      while (!seen()) {
        write(file, text)
        kotlinx.coroutines.delay(500)
      }
    }
  }

  private fun textMod(text: String) = """nikol.register({ render() { return nikol.ui.text("$text"); } });"""

  private fun <T> awaitValue(flow: kotlinx.coroutines.flow.Flow<T>, predicate: (T) -> Boolean): T = try {
    runBlocking { withTimeout(10_000) { flow.first(predicate) } }
  } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
    throw AssertionError("logged ${synchronized(logged) { logged.toList() }}; shown sides ${synchronized(shownSides) { shownSides.toList() }}; views ${sides?.views?.value}", e)
  }

  private fun sideMods(): SideMods {
    val lister = runtime(ModSlot.RIGHT).apply { start() }
    return SideMods(lister.sideMods) { id -> runtime(ModSlot.SIDE, only = id) }.also { closing += it; sides = it }
  }

  @Test
  fun everySideModRunsAtOnce() {
    mod("inbox", """{ "name": "Inbox", "slot": "side", "side": { "background": true }, "button": { "label": "Inbox" } }""", textMod("mail"))
    mod("simulators", """{ "name": "Simulators", "slot": "side", "side": { "width": 400, "background": true } }""", textMod("phones"))
    mod("timeline", """{ "slot": "right" }""", textMod("plan"))
    val side = sideMods()
    val views = awaitValue(side.views) { views -> views.size == 2 && views.all { it.panel?.tree != null } }
    assertEquals(listOf("inbox", "simulators"), views.map { it.id })
    assertEquals(listOf("mail", "phones"), views.map { (it.panel?.tree as? ModNode.Text)?.text })
    assertEquals(listOf(ModButton(label = "Inbox"), null), views.map { it.button })
    assertEquals(listOf(360, 400), views.map { it.width })
  }

  @Test
  fun aSideModTakenAwayStops() {
    mod("inbox", """{ "slot": "side", "side": { "background": true } }""", textMod("mail"))
    val side = sideMods()
    awaitValue(side.views) { views -> views.singleOrNull()?.panel?.tree != null }
    write(mods.resolve("inbox/manifest.json"), """{ "slot": "side", "side": { "background": true }, "enabled": false }""")
    awaitValue(side.views) { it.isEmpty() }
  }

  @Test
  fun aModPutsADotOnItsButton() {
    mod(
      "inbox",
      """{ "slot": "side", "side": { "background": true }, "button": { "label": "Inbox" } }""",
      """
        let count = 2;
        nikol.register({
          start() { nikol.button.badge(count > 0); },
          event(name) { if (name === "click") { count = 0; nikol.button.badge(false); } },
          render() { return nikol.ui.button("read", [nikol.ui.text(String(count))]); },
        });
      """,
    )
    val side = sideMods()
    awaitValue(side.views) { it.singleOrNull()?.badge == true }
    side.click("inbox", "read")
    awaitValue(side.views) { it.singleOrNull()?.badge == false }
  }

  @Test
  fun aModShowsACountOnTheDock() {
    val source = """
      nikol.register({
        start() { nikol.dock.badge(3); },
        event(name) { if (name === "click") nikol.dock.badge(0); },
        render() { return nikol.ui.text("mail"); },
      });
    """
    mod("inbox", """{ "slot": "side", "side": { "background": true } }""", source)
    mod("builds", """{ "slot": "side", "side": { "background": true } }""", source.replace("badge(3)", "badge(4)"))
    val side = sideMods()
    awaitValue(side.dockBadges) { it.sorted() == listOf(3, 4) }
    side.click("inbox", "read")
    awaitValue(side.dockBadges) { it.sorted() == listOf(0, 4) }
  }

  @Test
  fun aModsDockCountGoesWhenItIsLoadedAgainOrTakenAway() {
    val source = """nikol.register({ start() { nikol.dock.badge(3); }, event(name) { if (name === "click") nikol.dock.badge(5); }, render() { return nikol.ui.text("mail"); } });"""
    mod("inbox", """{ "slot": "side", "side": { "background": true } }""", source)
    val side = sideMods()
    awaitValue(side.dockBadges) { it == listOf(3) }
    side.click("inbox", "x")
    awaitValue(side.dockBadges) { it == listOf(5) }
    write(mods.resolve("inbox/main.js"), source + "\n")
    awaitValue(side.dockBadges) { it == listOf(3) }
    write(mods.resolve("inbox/manifest.json"), """{ "slot": "side", "side": { "background": true }, "enabled": false }""")
    awaitValue(side.dockBadges) { it.isEmpty() }
  }

  @Test
  fun aModThatFailsToLoadHasNoDockCount() {
    mod("inbox", """{ "slot": "side", "side": { "background": true } }""", "nikol.dock.badge(3); throw new Error('broken');")
    val side = sideMods()
    awaitValue(side.views) { it.singleOrNull()?.panel?.error != null }
    assertEquals(listOf(0), side.dockBadges.value)
  }

  @Test
  fun aFailedReloadKeepsTheCountOfTheVersionStillRunning() {
    mod("inbox", """{ "slot": "side", "side": { "background": true } }""", """nikol.register({ start() { nikol.dock.badge(3); }, render() { return nikol.ui.text("mail"); } });""")
    val side = sideMods()
    awaitValue(side.dockBadges) { it == listOf(3) }
    rewriteUntil(mods.resolve("inbox/main.js"), "nikol.dock.badge(7); throw new Error('broken');") { side.views.value.singleOrNull()?.panel?.error != null }
    assertEquals(listOf(3), side.dockBadges.value)
  }

  @Test
  fun aModStoppedForRunningTooLongHasNoDockCount() {
    val source = """nikol.register({ start() { nikol.dock.badge(3); }, event(name) { if (name === "click") while (true) {} }, render() { return nikol.ui.text("mail"); } });"""
    mod("inbox", """{ "slot": "side", "side": { "background": true } }""", source)
    val side = sideMods()
    awaitValue(side.dockBadges) { it == listOf(3) }
    side.click("inbox", "x")
    awaitValue(side.dockBadges) { it == listOf(0) }
  }

  @Test
  fun aSideModKeepsItsDataAcrossALoad() {
    val source = """
      let count = 0;
      nikol.register({
        start() { count = Number(nikol.data.read("count.txt") ?? "0"); },
        event(name) { if (name === "click") nikol.data.write("count.txt", String(count + 1)); count++; },
        render() { return nikol.ui.text(String(count)); },
      });
    """
    mod("counter", """{ "slot": "side", "side": { "background": true } }""", source)
    val side = sideMods()
    awaitValue(side.views) { (it.singleOrNull()?.panel?.tree as? ModNode.Text)?.text == "0" }
    side.click("counter", "x")
    awaitValue(side.views) { (it.singleOrNull()?.panel?.tree as? ModNode.Text)?.text == "1" }
    write(mods.resolve("counter/main.js"), source + "\n")
    awaitValue(side.views) { (it.singleOrNull()?.panel?.tree as? ModNode.Text)?.text == "1" && it.single().panel?.error == null }
    assertEquals("1", Files.readString(root.resolve("mod-data/counter/count.txt")))
  }

  @Test
  fun aSideModHearsWhenItIsShownAndHidden() {
    mod(
      "simulators",
      """{ "slot": "side", "side": { "background": true } }""",
      """
        const heard = [];
        nikol.register({
          event(name) { if (name === "shown" || name === "hidden") heard.push(name); },
          render() { return nikol.ui.text(heard.join(",") || "none"); },
        });
      """,
    )
    val side = sideMods()
    val text = { views: List<SideModView> -> (views.singleOrNull()?.panel?.tree as? ModNode.Text)?.text }
    awaitValue(side.views) { text(it) == "none" }
    shown.value = "simulators"
    awaitValue(side.views) { text(it) == "shown" }
    shown.value = "inbox"
    awaitValue(side.views) { text(it) == "shown,hidden" }
  }

  @Test
  fun aSideModGetsTheTtyOfItsTerminalAndLosesItWithTheTree() {
    mod(
      "simulators",
      """{ "slot": "side", "side": { "background": true } }""",
      """
        let tty = null;
        let open = true;
        nikol.register({
          event(name, payload) {
            if (name === "terminal") tty = payload.tty;
            if (name === "click") open = false;
          },
          render() { return open ? nikol.ui.column([nikol.ui.text(tty ?? "waiting"), nikol.ui.terminal("screen")]) : nikol.ui.text("list"); },
        });
      """,
    )
    val side = sideMods()
    val first = { views: List<SideModView> -> ((views.singleOrNull()?.panel?.tree as? ModNode.Column)?.children?.first() as? ModNode.Text)?.text }
    val tty = first(awaitValue(side.views) { first(it)?.startsWith("/dev/tty") == true })!!
    val session = terminals.session("simulators", "screen")!!
    assertTrue(java.io.File(tty).exists())
    side.click("simulators", "x")
    awaitValue(side.views) { (it.singleOrNull()?.panel?.tree as? ModNode.Text)?.text == "list" }
    waitFor { terminals.session("simulators", "screen") == null && session.isReleased }
  }

  @Test
  fun aSideModWithoutBackgroundRunsOnlyWhileShownAndFinishesWhatItStartsOnHiding() {
    mod(
      "simulators",
      """{ "slot": "side" }""",
      """
        nikol.register({
          event(name, payload) {
            if (name === "shown") nikol.exec("viewer", "sleep", ["30"], { timeout: 0 });
            if (name === "hidden") nikol.exec("shutdown", "sleep", ["0.3"]);
            if (name === "exec" && payload.id === "shutdown") nikol.data.write("shut.txt", String(payload.code));
          },
          render() { return nikol.ui.text("devices"); },
        });
      """,
    )
    val side = sideMods()
    awaitValue(side.views) { it.singleOrNull() != null }
    Thread.sleep(300)
    assertEquals(null, side.views.value.single().panel)
    shown.value = "simulators"
    awaitValue(side.views) { (it.single().panel?.tree as? ModNode.Text)?.text == "devices" }
    shown.value = null
    awaitValue(side.views) { it.single().panel == null }
    assertEquals("0", Files.readString(root.resolve("mod-data/simulators/shut.txt")))
  }

  private val markdownManifest = """{ "name": "Markdown", "slot": "side", "popup": { "width": 640 }, "button": { "label": "Markdown" } }"""

  @Test
  fun aSideModsPopupShowsItsSideWithProps() {
    mod(
      "markdown",
      // Without a button, as the example has: the side is listed all the same, so the popup can show it.
      """{ "name": "Markdown", "slot": "side", "popup": { "width": 640 } }""",
      """
        var opened = "none";
        nikol.register({
          event(name, payload) {
            if (name === "key" && payload.key === "enter") nikol.side.show({ file: "/a.md" });
            if (name === "open") opened = payload.props.file;
          },
          render() { return nikol.ui.text(nikol.place + ":" + opened); },
        });
      """,
    )
    val side = sideMods()
    val popup = runtime(ModSlot.POPUP).apply { start() }
    awaitValue(popup.popupMods) { it.singleOrNull()?.id == "markdown" }
    assertEquals(null, popup.popupMods.value.single().button)
    selected.value = "markdown"
    awaitValue(popup.panel) { (it?.tree as? ModNode.Text)?.text == "popup:none" }

    popup.key(kotlinx.serialization.json.JsonObject(mapOf("key" to kotlinx.serialization.json.JsonPrimitive("enter"))))
    awaitValue(side.views) { views -> (views.singleOrNull()?.panel?.tree as? ModNode.Text)?.text == "side:/a.md" }
    assertEquals(listOf("markdown" to """{"file":"/a.md"}"""), synchronized(shownSides) { shownSides.toList() })
    assertEquals(null, side.views.value.single().button)
  }

  @Test
  fun aSideIsShownOnlyAsTheAnswerToAClickOrAKey() {
    mod(
      "markdown",
      markdownManifest,
      """nikol.register({ start() { nikol.side.show({ file: "/a.md" }); }, render() { return nikol.ui.text(nikol.place); } });""",
    )
    val popup = runtime(ModSlot.POPUP).apply { start() }
    selected.value = "markdown"
    awaitValue(popup.panel) { (it?.tree as? ModNode.Text)?.text == "popup" }
    waitFor { synchronized(logged) { logged.any { "runs only while the mod handles a click or a key" in it } } }
    assertEquals(emptyList(), synchronized(shownSides) { shownSides.toList() })
  }

  @Test
  fun aPopupModHasNoSideToShow() {
    mod("plain", """{ "slot": "popup" }""", """nikol.register({ event() { nikol.side.show({}); }, render() { return nikol.ui.text("x"); } });""")
    val popup = runtime(ModSlot.POPUP).apply { start() }
    selected.value = "plain"
    awaitValue(popup.panel) { (it?.tree as? ModNode.Text)?.text == "x" }
    popup.click("any")
    waitFor { synchronized(logged) { logged.any { "only a side mod has a side to show" in it } } }
    assertEquals(emptyList(), synchronized(shownSides) { shownSides.toList() })
  }

  @Test
  fun aSideModsPopupLeavesTheBadgesToTheSide() {
    mod("markdown", markdownManifest, """nikol.register({ start() { nikol.dock.badge(3); nikol.button.badge(true); }, render() { return nikol.ui.text(nikol.place); } });""")
    val popup = runtime(ModSlot.POPUP).apply { start() }
    selected.value = "markdown"
    awaitValue(popup.panel) { (it?.tree as? ModNode.Text)?.text == "popup" }
    assertEquals(0, popup.dockBadge.value)
    assertEquals(false, popup.badge.value)
  }

  @Test
  fun propsForASideNotYetStartedWaitForIt() {
    val lister = MutableStateFlow<List<io.github.mataku.nikol.mod.ListedMod>>(emptyList())
    mod("markdown", markdownManifest, """var f = "none"; nikol.register({ event(n, p) { if (n === "open") f = p.props.file; }, render() { return nikol.ui.text(f); } });""")
    val side = SideMods(lister) { id -> runtime(ModSlot.SIDE, only = id) }.also { closing += it; sides = it }
    side.open("markdown", """{"file":"/a.md"}""")
    shown.value = "markdown"
    lister.value = listOf(io.github.mataku.nikol.mod.ListedMod("markdown", "Markdown"))
    awaitValue(side.views) { (it.singleOrNull()?.panel?.tree as? ModNode.Text)?.text == "/a.md" }
  }

  // The collector of the listing starts on another thread and may first read the empty listing after the open, which must not drop the props.
  // The sleep lets it read that listing; without it the test passes either way, so it never fails for the wrong reason.
  @Test
  fun propsWaitThroughTheListingFromBeforeTheOpen() {
    val lister = MutableStateFlow<List<io.github.mataku.nikol.mod.ListedMod>>(emptyList())
    mod("markdown", markdownManifest, """var f = "none"; nikol.register({ event(n, p) { if (n === "open") f = p.props.file; }, render() { return nikol.ui.text(f); } });""")
    val side = SideMods(lister) { id -> runtime(ModSlot.SIDE, only = id) }.also { closing += it; sides = it }
    side.open("markdown", """{"file":"/a.md"}""")
    Thread.sleep(200)
    shown.value = "markdown"
    lister.value = listOf(io.github.mataku.nikol.mod.ListedMod("markdown", "Markdown"))
    awaitValue(side.views) { (it.singleOrNull()?.panel?.tree as? ModNode.Text)?.text == "/a.md" }
  }

  // A listing after the open that still lacks the mod means the mod went away, so a mod later added under its id starts without the props.
  @Test
  fun propsAreDroppedByALaterListingWithoutTheirMod() {
    val lister = MutableStateFlow<List<io.github.mataku.nikol.mod.ListedMod>>(emptyList())
    mod("inbox", """{ "name": "Inbox", "slot": "side" }""", textMod("mail"))
    mod("markdown", markdownManifest, """var f = "none"; nikol.register({ event(n, p) { if (n === "open") f = p.props.file; }, render() { return nikol.ui.text(f); } });""")
    val side = SideMods(lister) { id -> runtime(ModSlot.SIDE, only = id) }.also { closing += it; sides = it }
    side.open("markdown", """{"file":"/a.md"}""")
    lister.value = listOf(io.github.mataku.nikol.mod.ListedMod("inbox", "Inbox"))
    awaitValue(side.views) { views -> views.singleOrNull()?.id == "inbox" }
    shown.value = "markdown"
    lister.value = listOf(io.github.mataku.nikol.mod.ListedMod("inbox", "Inbox"), io.github.mataku.nikol.mod.ListedMod("markdown", "Markdown"))
    awaitValue(side.views) { views -> (views.find { it.id == "markdown" }?.panel?.tree as? ModNode.Text)?.text == "none" }
  }

  // A listing handed to the collector just before close, and processed after it, must not start a runtime that nothing will close.
  // The listing pauses between handing on a value and the collector's work on it, the window close can fall into.
  @Test
  fun aListingReceivedBeforeCloseStartsNoRuntimeAfterIt() {
    val listing = PausingListing(emptyList())
    val started = java.util.Collections.synchronizedList(mutableListOf<String>())
    mod("markdown", markdownManifest, textMod("doc"))
    val side = SideMods(listing) { id -> started += id; runtime(ModSlot.SIDE, only = id) }.also { closing += it }
    // SideMods reads the latest listing when it handles one, so the empty one must be handled before the next is set, or it would start the mod there.
    assertTrue(listing.firstHandled.await(10, java.util.concurrent.TimeUnit.SECONDS))
    listing.pauseOn = "markdown"
    listing.value = listOf(io.github.mataku.nikol.mod.ListedMod("markdown", "Markdown"))
    assertTrue(listing.paused.await(10, java.util.concurrent.TimeUnit.SECONDS))
    side.close()
    listing.resume.countDown()
    assertTrue(listing.handled.await(10, java.util.concurrent.TimeUnit.SECONDS))
    assertEquals(emptyList(), started.toList())
  }

  @OptIn(kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi::class)
  private class PausingListing(initial: List<io.github.mataku.nikol.mod.ListedMod>) : kotlinx.coroutines.flow.StateFlow<List<io.github.mataku.nikol.mod.ListedMod>> {
    private val flow = MutableStateFlow(initial)
    @Volatile var pauseOn: String? = null
    val paused = java.util.concurrent.CountDownLatch(1)
    val resume = java.util.concurrent.CountDownLatch(1)
    val handled = java.util.concurrent.CountDownLatch(1)
    val firstHandled = java.util.concurrent.CountDownLatch(1)

    override var value: List<io.github.mataku.nikol.mod.ListedMod>
      get() = flow.value
      set(listing) { flow.value = listing }

    override val replayCache: List<List<io.github.mataku.nikol.mod.ListedMod>> get() = flow.replayCache

    override suspend fun collect(collector: kotlinx.coroutines.flow.FlowCollector<List<io.github.mataku.nikol.mod.ListedMod>>): Nothing = flow.collect { listing ->
      val pausing = listing.any { it.id == pauseOn }
      if (pausing) {
        paused.countDown()
        resume.await()
      }
      collector.emit(listing)
      firstHandled.countDown()
      if (pausing) handled.countDown()
    }
  }
}
