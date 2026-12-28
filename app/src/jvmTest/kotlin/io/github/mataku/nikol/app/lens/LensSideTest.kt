package io.github.mataku.nikol.app.lens

import io.github.mataku.nikol.app.NEEDS_NATIVE_FILES
import io.github.mataku.nikol.lens.core.LensButton
import io.github.mataku.nikol.lens.runtime.LensData
import io.github.mataku.nikol.lens.runtime.LensFiles
import io.github.mataku.nikol.lens.core.LensLimits
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.lens.runtime.LensRuntime
import io.github.mataku.nikol.lens.core.LensSlot
import io.github.mataku.nikol.lens.runtime.LensState
import io.github.mataku.nikol.lens.runtime.SharedLensState
import io.github.mataku.nikol.lens.runtime.SideLensView
import io.github.mataku.nikol.lens.runtime.SideLenses
import io.github.mataku.nikol.app.process.Bell
import io.github.mataku.nikol.test.support.macOnly
import kotlin.io.path.deleteRecursively
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LensSideTest {
  private val root: Path = Files.createTempDirectory("nikol-lens-side")
  private val home: Path = root.resolve("home").createDirectories()
  private val lenses: Path = root.resolve("lenses").createDirectories()
  private val logged = mutableListOf<String>()
  private val stateFlow = MutableStateFlow(LensState(emptyList(), focused = true))
  private val states = stateFlow.map(::SharedLensState)
  private val closing = mutableListOf<AutoCloseable>()
  private var tick = 1_000_000L

  private val shown = MutableStateFlow<String?>(null)
  private val terminals = LensTerminals().also { closing += it }

  private val loggedBell = Bell()

  // Polled: a terminal session's release reports nothing to wait on.
  private fun waitFor(condition: () -> Boolean) = runBlocking { withTimeout(10_000) { while (!condition()) kotlinx.coroutines.delay(10) } }

  private val selected = MutableStateFlow<String?>(null)
  private val shownSides = mutableListOf<Pair<String, String>>()
  private var sides: SideLenses? = null
  private var limits = LensLimits()

  private fun runtime(slot: LensSlot, only: String? = null): LensRuntime = LensRuntime(
    lenses,
    LensFiles(home),
    states,
    { _, _ -> },
    limits = limits,
    log = {
      synchronized(logged) { logged += it }
      logLines.put(it)
      loggedBell.ring()
    },
    slot = slot,
    only = only,
    data = LensData(root.resolve("lens-data")),
    shown = only?.let { id -> shown.map { it == id } },
    terminals = terminals,
    selected = if (slot == LensSlot.POPUP) selected else null,
    showSide = { id, props ->
      synchronized(shownSides) { shownSides += id to props }
      sides?.open(id, props)
      shown.value = id
    },
    hideSide = { id -> hiddenSides.put(id) },
  ).also { closing += it }

  private val hiddenSides = LinkedBlockingQueue<String>()
  private val logLines = LinkedBlockingQueue<String>()

  private fun awaitLogged(part: String) {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
    while (true) {
      val line = logLines.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS) ?: throw AssertionError("never logged \"$part\"; logged ${synchronized(logged) { logged.toList() }}")
      if (part in line) return
    }
  }

  @AfterTest
  fun cleanUp() {
    closing.reversed().forEach { it.close() }
    root.deleteRecursively()
  }

  private fun write(file: Path, text: String) {
    file.parent.createDirectories()
    file.writeText(text)
    Files.setLastModifiedTime(file, FileTime.fromMillis(tick++ * 1000))
  }

  private fun lens(folder: String, manifest: String, source: String) {
    write(lenses.resolve("$folder/manifest.json"), manifest)
    write(lenses.resolve("$folder/main.js"), source)
  }

  // A write right after a load can land before the folder's watch has started, so it is repeated until the runtime sees it.
  private fun rewriteUntil(file: Path, text: String, seen: () -> Boolean) = runBlocking {
    withTimeout(10_000) {
      while (!seen()) {
        write(file, text)
        // Checks often but writes only every 500 ms, so that a reload still running is not started again.
        repeat(50) { if (!seen()) kotlinx.coroutines.delay(10) }
      }
    }
  }

  private fun textLens(text: String) = """nikol.register({ render() { return nikol.ui.text("$text"); } });"""

  private fun <T> awaitValue(flow: kotlinx.coroutines.flow.Flow<T>, predicate: (T) -> Boolean): T = try {
    runBlocking { withTimeout(10_000) { flow.first(predicate) } }
  } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
    throw AssertionError("logged ${synchronized(logged) { logged.toList() }}; shown sides ${synchronized(shownSides) { shownSides.toList() }}; views ${sides?.views?.value}", e)
  }

  private fun sideLenses(): SideLenses {
    val lister = runtime(LensSlot.RIGHT).apply { start() }
    return SideLenses(lister.sideLenses) { id -> runtime(LensSlot.SIDE, only = id) }.also { closing += it; sides = it }
  }

  @Test
  fun everySideLensRunsAtOnce() {
    lens("inbox", """{ "name": "Inbox", "slot": "side", "side": { "background": true }, "button": { "label": "Inbox" } }""", textLens("mail"))
    lens("simulators", """{ "name": "Simulators", "slot": "side", "side": { "width": 400, "background": true } }""", textLens("phones"))
    lens("timeline", """{ "slot": "right" }""", textLens("plan"))
    val side = sideLenses()
    val views = awaitValue(side.views) { views -> views.size == 2 && views.all { it.panel?.tree != null } }
    assertEquals(listOf("inbox", "simulators"), views.map { it.id })
    assertEquals(listOf("mail", "phones"), views.map { (it.panel?.tree as? LensNode.Text)?.text })
    assertEquals(listOf(LensButton(label = "Inbox"), null), views.map { it.button })
    assertEquals(listOf(360, 400), views.map { it.width })
  }

  @Test
  fun onlyASideLensWithoutATabBarButtonOrThatAsksShowsItsCloseButton() {
    lens("a-button", """{ "slot": "side", "side": { "background": true }, "button": { "label": "A" } }""", textLens("a"))
    lens("b-no-button", """{ "slot": "side", "side": { "background": true, "closeButton": false } }""", textLens("b"))
    lens("c-asks", """{ "slot": "side", "side": { "background": true, "closeButton": true }, "button": { "label": "C" } }""", textLens("c"))
    lens("d-unreadable-icon", """{ "slot": "side", "side": { "background": true, "closeButton": false }, "button": { "icon": "gone.svg" } }""", textLens("d"))
    val side = sideLenses()
    val views = awaitValue(side.views) { views -> views.size == 4 }
    assertEquals(listOf(false, true, true, true), views.map { it.closeButton })
  }

  @Test
  fun aSideLensTakenAwayStops() {
    lens("inbox", """{ "slot": "side", "side": { "background": true } }""", textLens("mail"))
    val side = sideLenses()
    awaitValue(side.views) { views -> views.singleOrNull()?.panel?.tree != null }
    write(lenses.resolve("inbox/manifest.json"), """{ "slot": "side", "side": { "background": true }, "enabled": false }""")
    awaitValue(side.views) { it.isEmpty() }
  }

  @Test
  fun aLensPutsADotOnItsButton() {
    lens(
      "inbox",
      """{ "slot": "side", "side": { "background": true }, "button": { "label": "Inbox" } }""",
      """
        let count = 2;
        nikol.register({
          start() { nikol.button.badge(count > 0); },
          render() { return nikol.ui.button("read", [nikol.ui.text(String(count))], { onClick: () => { count = 0; nikol.button.badge(false); } }); },
        });
      """,
    )
    val side = sideLenses()
    awaitValue(side.views) { it.singleOrNull()?.badge == true }
    side.click("inbox", "read")
    awaitValue(side.views) { it.singleOrNull()?.badge == false }
  }

  @Test
  fun aLensShowsACountOnTheDock() {
    val source = """
      nikol.register({
        start() { nikol.dock.badge(3); },
        render() { return nikol.ui.button("read", [nikol.ui.text("mail")], { onClick: () => nikol.dock.badge(0) }); },
      });
    """
    lens("inbox", """{ "slot": "side", "side": { "background": true } }""", source)
    lens("builds", """{ "slot": "side", "side": { "background": true } }""", source.replace("badge(3)", "badge(4)"))
    val side = sideLenses()
    awaitValue(side.dockBadges) { it.sorted() == listOf(3, 4) }
    side.click("inbox", "read")
    awaitValue(side.dockBadges) { it.sorted() == listOf(0, 4) }
  }

  @Test
  fun aLensDockCountGoesWhenItIsLoadedAgainOrTakenAway() {
    val source = """nikol.register({ start() { nikol.dock.badge(3); }, render() { return nikol.ui.button("x", [nikol.ui.text("mail")], { onClick: () => nikol.dock.badge(5) }); } });"""
    lens("inbox", """{ "slot": "side", "side": { "background": true } }""", source)
    val side = sideLenses()
    awaitValue(side.dockBadges) { it == listOf(3) }
    side.click("inbox", "x")
    awaitValue(side.dockBadges) { it == listOf(5) }
    write(lenses.resolve("inbox/main.js"), source + "\n")
    awaitValue(side.dockBadges) { it == listOf(3) }
    write(lenses.resolve("inbox/manifest.json"), """{ "slot": "side", "side": { "background": true }, "enabled": false }""")
    awaitValue(side.dockBadges) { it.isEmpty() }
  }

  @Test
  fun aLensThatFailsToLoadHasNoDockCount() {
    lens("inbox", """{ "slot": "side", "side": { "background": true } }""", "nikol.dock.badge(3); throw new Error('broken');")
    val side = sideLenses()
    awaitValue(side.views) { it.singleOrNull()?.panel?.error != null }
    assertEquals(listOf(0), side.dockBadges.value)
  }

  @Test
  fun aFailedReloadKeepsTheCountOfTheVersionStillRunning() {
    lens("inbox", """{ "slot": "side", "side": { "background": true } }""", """nikol.register({ start() { nikol.dock.badge(3); }, render() { return nikol.ui.text("mail"); } });""")
    val side = sideLenses()
    awaitValue(side.dockBadges) { it == listOf(3) }
    rewriteUntil(lenses.resolve("inbox/main.js"), "nikol.dock.badge(7); throw new Error('broken');") { side.views.value.singleOrNull()?.panel?.error != null }
    assertEquals(listOf(3), side.dockBadges.value)
  }

  @Test
  fun aLensStoppedForRunningTooLongHasNoDockCount() {
    val source = """nikol.register({ start() { nikol.dock.badge(3); }, render() { return nikol.ui.button("x", [nikol.ui.text("mail")], { onClick: () => { while (true) {} } }); } });"""
    lens("inbox", """{ "slot": "side", "side": { "background": true } }""", source)
    limits = LensLimits(callMillis = 300)
    val side = sideLenses()
    awaitValue(side.dockBadges) { it == listOf(3) }
    side.click("inbox", "x")
    awaitValue(side.dockBadges) { it == listOf(0) }
  }

  @Test
  fun aSideLensKeepsItsDataAcrossALoad() {
    val source = """
      let count = 0;
      nikol.register({
        start() { count = Number(nikol.data.read("count.txt") ?? "0"); },
        render() { return nikol.ui.button("x", [nikol.ui.text(String(count))], { onClick: () => { nikol.data.write("count.txt", String(count + 1)); count++; } }); },
      });
    """
    lens("counter", """{ "slot": "side", "side": { "background": true } }""", source)
    val counted = { views: List<SideLensView> -> ((views.singleOrNull()?.panel?.tree as? LensNode.Button)?.children?.singleOrNull() as? LensNode.Text)?.text }
    val side = sideLenses()
    awaitValue(side.views) { counted(it) == "0" }
    side.click("counter", "x")
    awaitValue(side.views) { counted(it) == "1" }
    write(lenses.resolve("counter/main.js"), source + "\n")
    awaitValue(side.views) { counted(it) == "1" && it.single().panel?.error == null }
    assertEquals("1", Files.readString(root.resolve("lens-data/counter/count.txt")))
  }

  @Test
  fun aSideLensHearsWhenItIsShownAndHidden() {
    lens(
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
    val side = sideLenses()
    val text = { views: List<SideLensView> -> (views.singleOrNull()?.panel?.tree as? LensNode.Text)?.text }
    awaitValue(side.views) { text(it) == "none" }
    shown.value = "simulators"
    awaitValue(side.views) { text(it) == "shown" }
    shown.value = "inbox"
    awaitValue(side.views) { text(it) == "shown,hidden" }
  }

  @Test
  fun aSideLensGetsTheTtyOfItsTerminalAndLosesItWithTheTree() {
    macOnly(NEEDS_NATIVE_FILES)
    lens(
      "simulators",
      """{ "slot": "side", "side": { "background": true }, "permissions": { "exec": { "sh": { "program": "sh", "args": "*" } } } }""",
      """
        let tty = null;
        let open = true;
        nikol.register({
          event(name, payload) { if (name === "terminal") tty = payload.tty; },
          render() {
            const close = nikol.ui.button("x", [], { onClick: () => { open = false; } });
            return open ? nikol.ui.column([nikol.ui.text(tty ?? "waiting"), close, nikol.ui.terminal("screen")]) : nikol.ui.text("list");
          },
        });
      """,
    )
    val side = sideLenses()
    val first = { views: List<SideLensView> -> ((views.singleOrNull()?.panel?.tree as? LensNode.Column)?.children?.first() as? LensNode.Text)?.text }
    val tty = first(awaitValue(side.views) { first(it)?.startsWith("/dev/tty") == true })!!
    val session = terminals.session("simulators", "screen")!!
    assertTrue(java.io.File(tty).exists())
    side.click("simulators", "x")
    awaitValue(side.views) { (it.singleOrNull()?.panel?.tree as? LensNode.Text)?.text == "list" }
    waitFor { terminals.session("simulators", "screen") == null && session.isReleased }
  }

  @Test
  fun aSideLensWithoutBackgroundRunsOnlyWhileShownAndFinishesWhatItStartsOnHiding() {
    lens(
      "simulators",
      """{ "slot": "side", "permissions": { "exec": { "sleep": { "program": "sleep", "args": "*" } } } }""",
      """
        nikol.register({
          event(name, payload) {
            if (name === "shown") nikol.exec("sleep", ["30"], { id: "viewer", timeout: 0 });
            if (name === "hidden") nikol.exec("sleep", ["0.3"], { id: "shutdown" });
            if (name === "exec" && payload.id === "shutdown") nikol.data.write("shut.txt", String(payload.code));
          },
          render() { return nikol.ui.text("devices"); },
        });
      """,
    )
    val side = sideLenses()
    awaitValue(side.views) { it.singleOrNull() != null }
    // Bounded by a time: a lens that is not started gives no event that says so.
    @Suppress("SleepCall") Thread.sleep(300)
    assertEquals(null, side.views.value.single().panel)
    shown.value = "simulators"
    awaitValue(side.views) { (it.single().panel?.tree as? LensNode.Text)?.text == "devices" }
    shown.value = null
    awaitValue(side.views) { it.single().panel == null }
    assertEquals("0", Files.readString(root.resolve("lens-data/simulators/shut.txt")))
  }

  private val markdownManifest = """{ "name": "Markdown", "slot": "side", "popup": { "width": 640 }, "button": { "label": "Markdown" } }"""

  @Test
  fun aSideLensPopupShowsItsSideWithProps() {
    lens(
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
    val side = sideLenses()
    val popup = runtime(LensSlot.POPUP).apply { start() }
    awaitValue(popup.popupLenses) { it.singleOrNull()?.id == "markdown" }
    assertEquals(null, popup.popupLenses.value.single().button)
    selected.value = "markdown"
    awaitValue(popup.panel) { (it?.tree as? LensNode.Text)?.text == "popup:none" }

    popup.key(kotlinx.serialization.json.JsonObject(mapOf("key" to kotlinx.serialization.json.JsonPrimitive("enter"))))
    awaitValue(side.views) { views -> (views.singleOrNull()?.panel?.tree as? LensNode.Text)?.text == "side:/a.md" }
    assertEquals(listOf("markdown" to """{"file":"/a.md"}"""), synchronized(shownSides) { shownSides.toList() })
    assertEquals(null, side.views.value.single().button)
  }

  @Test
  fun aSideIsShownOnlyAsTheAnswerToAClickOrAKey() {
    lens(
      "markdown",
      markdownManifest,
      """nikol.register({ start() { nikol.side.show({ file: "/a.md" }); }, render() { return nikol.ui.text(nikol.place); } });""",
    )
    val popup = runtime(LensSlot.POPUP).apply { start() }
    selected.value = "markdown"
    awaitValue(popup.panel) { (it?.tree as? LensNode.Text)?.text == "popup" }
    assertTrue(loggedBell.await(10) { synchronized(logged) { logged.any { "runs only while the lens handles a click or a key" in it } } })
    assertEquals(emptyList(), synchronized(shownSides) { shownSides.toList() })
  }

  @Test
  fun aSideLensHidesItsOwnSideOnAClick() {
    lens(
      "inbox",
      """{ "slot": "side", "side": { "background": true, "closeButton": false }, "button": { "label": "Inbox" } }""",
      """nikol.register({ render() { return nikol.ui.closeButton("close", { onClick: () => nikol.side.hide() }); } });""",
    )
    val side = sideLenses()
    awaitValue(side.views) { views -> views.singleOrNull()?.panel?.tree == LensNode.CloseButton("close") }
    side.click("inbox", "close")
    assertEquals("inbox", hiddenSides.poll(10, TimeUnit.SECONDS))
  }

  @Test
  fun aSideIsHiddenOnlyAsTheAnswerToAClickOrAKey() {
    lens(
      "inbox",
      """{ "slot": "side", "side": { "background": true } }""",
      """nikol.register({ start() { nikol.side.hide(); }, render() { return nikol.ui.text("mail"); } });""",
    )
    val side = sideLenses()
    awaitValue(side.views) { views -> views.singleOrNull()?.panel?.tree != null }
    awaitLogged("lens.side.hide runs only while the lens handles a click or a key")
    assertEquals(emptyList(), hiddenSides.toList())
  }

  @Test
  fun aPopupLensHasNoSideToHide() {
    lens("plain", """{ "slot": "popup" }""", """nikol.register({ render() { return nikol.ui.button("any", [], { onClick: () => nikol.side.hide() }); } });""")
    val popup = runtime(LensSlot.POPUP).apply { start() }
    selected.value = "plain"
    awaitValue(popup.panel) { it?.tree is LensNode.Button }
    popup.click("any")
    awaitLogged("only a side lens has a side to hide")
    assertEquals(emptyList(), hiddenSides.toList())
  }

  @Test
  fun aPopupLensHasNoSideToShow() {
    lens("plain", """{ "slot": "popup" }""", """nikol.register({ render() { return nikol.ui.button("any", [], { onClick: () => nikol.side.show({}) }); } });""")
    val popup = runtime(LensSlot.POPUP).apply { start() }
    selected.value = "plain"
    awaitValue(popup.panel) { it?.tree is LensNode.Button }
    popup.click("any")
    assertTrue(loggedBell.await(10) { synchronized(logged) { logged.any { "only a side lens has a side to show" in it } } })
    assertEquals(emptyList(), synchronized(shownSides) { shownSides.toList() })
  }

  @Test
  fun aSideLensPopupLeavesTheBadgesToTheSide() {
    lens("markdown", markdownManifest, """nikol.register({ start() { nikol.dock.badge(3); nikol.button.badge(true); }, render() { return nikol.ui.text(nikol.place); } });""")
    val popup = runtime(LensSlot.POPUP).apply { start() }
    selected.value = "markdown"
    awaitValue(popup.panel) { (it?.tree as? LensNode.Text)?.text == "popup" }
    assertEquals(0, popup.dockBadge.value)
    assertEquals(false, popup.badge.value)
  }

  // The collector of the listing starts on another thread and may first read the empty listing after the open, which must not drop the props.
  // Held there until the open, and let go on before the lens is listed, so that it is what happens every time.
  @Test
  fun propsWaitThroughTheListingFromBeforeTheOpen() {
    val lister = PausingListing(emptyList(), pauseFirst = true)
    lens("markdown", markdownManifest, """var f = "none"; nikol.register({ event(n, p) { if (n === "open") f = p.props.file; }, render() { return nikol.ui.text(f); } });""")
    val side = SideLenses(lister) { id -> runtime(LensSlot.SIDE, only = id) }.also { closing += it; sides = it }
    assertTrue(lister.paused.await(10, java.util.concurrent.TimeUnit.SECONDS))
    side.open("markdown", """{"file":"/a.md"}""")
    lister.resume.countDown()
    assertTrue(lister.firstHandled.await(10, java.util.concurrent.TimeUnit.SECONDS))
    shown.value = "markdown"
    lister.value = listOf(io.github.mataku.nikol.lens.runtime.ListedLens("markdown", "Markdown"))
    awaitValue(side.views) { (it.singleOrNull()?.panel?.tree as? LensNode.Text)?.text == "/a.md" }
  }

  // A listing after the open that still lacks the lens means the lens went away, so a lens later added under its id starts without the props.
  @Test
  fun propsAreDroppedByALaterListingWithoutTheirLens() {
    val lister = MutableStateFlow<List<io.github.mataku.nikol.lens.runtime.ListedLens>>(emptyList())
    lens("inbox", """{ "name": "Inbox", "slot": "side" }""", textLens("mail"))
    lens("markdown", markdownManifest, """var f = "none"; nikol.register({ event(n, p) { if (n === "open") f = p.props.file; }, render() { return nikol.ui.text(f); } });""")
    val side = SideLenses(lister) { id -> runtime(LensSlot.SIDE, only = id) }.also { closing += it; sides = it }
    side.open("markdown", """{"file":"/a.md"}""")
    lister.value = listOf(io.github.mataku.nikol.lens.runtime.ListedLens("inbox", "Inbox"))
    awaitValue(side.views) { views -> views.singleOrNull()?.id == "inbox" }
    shown.value = "markdown"
    lister.value = listOf(io.github.mataku.nikol.lens.runtime.ListedLens("inbox", "Inbox"), io.github.mataku.nikol.lens.runtime.ListedLens("markdown", "Markdown"))
    awaitValue(side.views) { views -> (views.find { it.id == "markdown" }?.panel?.tree as? LensNode.Text)?.text == "none" }
  }

  // A listing handed to the collector just before close, and processed after it, must not start a runtime that nothing will close.
  // The listing pauses between handing on a value and the collector's work on it, the window close can fall into.
  @Test
  fun aListingReceivedBeforeCloseStartsNoRuntimeAfterIt() {
    val listing = PausingListing(emptyList())
    val started = java.util.Collections.synchronizedList(mutableListOf<String>())
    lens("markdown", markdownManifest, textLens("doc"))
    val side = SideLenses(listing) { id -> started += id; runtime(LensSlot.SIDE, only = id) }.also { closing += it }
    // SideLenses reads the latest listing when it handles one, so the empty one must be handled before the next is set, or it would start the lens there.
    assertTrue(listing.firstHandled.await(10, java.util.concurrent.TimeUnit.SECONDS))
    listing.pauseOn = "markdown"
    listing.value = listOf(io.github.mataku.nikol.lens.runtime.ListedLens("markdown", "Markdown"))
    assertTrue(listing.paused.await(10, java.util.concurrent.TimeUnit.SECONDS))
    side.close()
    listing.resume.countDown()
    assertTrue(listing.handled.await(10, java.util.concurrent.TimeUnit.SECONDS))
    assertEquals(emptyList(), started.toList())
  }

  @OptIn(kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi::class)
  private class PausingListing(initial: List<io.github.mataku.nikol.lens.runtime.ListedLens>, private val pauseFirst: Boolean = false) : kotlinx.coroutines.flow.StateFlow<List<io.github.mataku.nikol.lens.runtime.ListedLens>> {
    private val flow = MutableStateFlow(initial)
    @Volatile var pauseOn: String? = null
    val paused = java.util.concurrent.CountDownLatch(1)
    val resume = java.util.concurrent.CountDownLatch(1)
    val handled = java.util.concurrent.CountDownLatch(1)
    val firstHandled = java.util.concurrent.CountDownLatch(1)

    override var value: List<io.github.mataku.nikol.lens.runtime.ListedLens>
      get() = flow.value
      set(listing) { flow.value = listing }

    override val replayCache: List<List<io.github.mataku.nikol.lens.runtime.ListedLens>> get() = flow.replayCache

    override suspend fun collect(collector: kotlinx.coroutines.flow.FlowCollector<List<io.github.mataku.nikol.lens.runtime.ListedLens>>): Nothing = flow.collect { listing ->
      val pausing = listing.any { it.id == pauseOn } || (pauseFirst && firstHandled.count > 0)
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
