package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensPopup
import io.github.mataku.nikol.lens.core.LensSlot
import io.github.mataku.nikol.lens.core.MAX_MANIFEST_BYTES
import kotlin.concurrent.thread
import kotlin.io.path.deleteRecursively
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LensPopupTest {
  private val root: Path = Files.createTempDirectory("nikol-lens-popup")
  private val home: Path = root.resolve("home").createDirectories()
  private val lenses: Path = root.resolve("lenses").createDirectories()
  private val commands = mutableListOf<String>()
  private val logged = mutableListOf<String>()
  private val stateFlow = MutableStateFlow(LensState(emptyList(), focused = true))
  private val states = stateFlow.map(::SharedLensState)
  private val selected = MutableStateFlow<String?>(null)
  private val runtimes = mutableListOf<LensRuntime>()
  private var tick = 1_000_000L

  private val changes = Changes()

  private fun logLine(line: String) {
    synchronized(logged) { logged += line }
    changes.changed()
  }

  private fun runtime(slot: LensSlot): LensRuntime = LensRuntime(
    lenses,
    LensFiles(home),
    states,
    { name, _ ->
      synchronized(commands) { commands += name }
      changes.changed()
    },
    log = ::logLine,
    slot = slot,
    selected = if (slot == LensSlot.POPUP) selected else null,
  ).also {
    it.afterCheck = changes::changed
    runtimes += it
  }

  @AfterTest
  fun cleanUp() {
    runtimes.forEach { it.close() }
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

  private fun textLens(text: String) = """nikol.register({ render() { return nikol.ui.text("$text"); } });"""

  private fun LensRuntime.await(predicate: (LensPanel?) -> Boolean): LensPanel? = try {
    runBlocking { withTimeout(10_000) { panel.first(predicate) } }
  } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
    throw AssertionError("panel stayed ${panel.value}; logged ${synchronized(logged) { logged.toList() }}", e)
  }

  private fun LensPanel?.text(): String? = (this?.tree as? LensNode.Text)?.text

  private fun waitFor(condition: () -> Boolean) = changes.await(condition = condition)

  @Test
  fun aPopupLensRunsOnlyWhileItIsOpen() {
    lens("containers", """{ "name": "Containers", "slot": "popup", "popup": { "width": 860 } }""", textLens("open"))
    val popup = runtime(LensSlot.POPUP).apply { start() }
    waitFor { popup.checks > 0 }
    assertNull(popup.panel.value)

    selected.value = "containers"
    val shown = popup.await { it.text() == "open" }
    assertEquals("containers", shown?.id)
    assertEquals(LensPopup(width = 860), shown?.popup)

    selected.value = null
    popup.await { it == null }
  }

  // A popup has the keyboard from the moment it opens, so its field may show in the first tree.
  // The popup opened before stayed loaded, so its next render showed under the name of the one that could not start.
  @Test
  fun aPopupThatCannotStartEndsTheOneOpenBeforeIt() {
    lens("first", """{ "slot": "popup" }""", """nikol.register({ render(state) { console.log("first drew " + state.focused); return nikol.ui.text("first"); } });""")
    write(lenses.resolve("second/manifest.json"), """{ "slot": "popup" }""")
    val popup = runtime(LensSlot.POPUP).apply { start() }
    selected.value = "first"
    popup.await { it.text() == "first" }

    selected.value = "second"
    val failed = popup.await { it?.id == "second" && it.error != null }
    assertTrue(failed?.error.orEmpty().startsWith("could not read main.js"), failed?.error)
    assertNull(failed?.tree)

    stateFlow.value = LensState(emptyList(), focused = false)
    write(lenses.resolve("second/main.js"), textLens("second"))
    assertEquals("second", popup.await { it.text() == "second" }?.id)
    assertEquals(emptyList(), synchronized(logged) { logged.filter { "first drew false" in it } })
  }

  @Test
  fun aPopupsTextFieldShowsFromTheStartAndSendsWhatIsTyped() {
    lens(
      "history",
      """{ "slot": "popup" }""",
      """
      let typed = "";
      nikol.register({
        render() {
          const onChange = (payload) => { typed = payload.id + ":" + payload.text; };
          return nikol.ui.column([nikol.ui.textField("q", "", { placeholder: "Search", onChange }), nikol.ui.text(typed)]);
        },
      });
      """,
    )
    val popup = runtime(LensSlot.POPUP).apply { start() }
    selected.value = "history"
    val shown = popup.await { (it?.tree as? LensNode.Column)?.children?.firstOrNull() is LensNode.TextField }
    assertEquals(LensNode.TextField("q", "", "Search"), (shown?.tree as LensNode.Column).children.first())
    popup.change("q", "n")
    popup.change("q", "ni")
    popup.change("q", "nikol")
    popup.await { ((it?.tree as? LensNode.Column)?.children?.getOrNull(1) as? LensNode.Text)?.text == "q:nikol" }
  }

  @Test
  fun aClosedPopupGetsNoMoreTimers() {
    lens(
      "ticker",
      """{ "slot": "popup" }""",
      """
      nikol.register({
        start() { nikol.timer.after(125, "tick"); },
        event(name) { if (name === "timer") { console.log("tick"); nikol.timer.after(125, "tick"); } },
        render() { return nikol.ui.text("ticking"); },
      });
      """,
    )
    lens(
      "later",
      """{ "slot": "popup" }""",
      """
      nikol.register({
        start() { nikol.timer.after(125, "later"); },
        event(name) { if (name === "timer") console.log("later fired"); },
        render() { return nikol.ui.text("later"); },
      });
      """,
    )
    val popup = runtime(LensSlot.POPUP).apply { start() }
    selected.value = "ticker"
    waitFor { synchronized(logged) { logged.any { it.endsWith("tick") } } }
    selected.value = null
    popup.await { it == null }
    popup.awaitQueued()
    val ticks = synchronized(logged) { logged.count { it.endsWith("tick") } }
    // A timer of the same length set after the close: one the ticker still had, set before it, would have fired first.
    selected.value = "later"
    waitFor { synchronized(logged) { logged.any { it.endsWith("later fired") } } }
    assertEquals(ticks, synchronized(logged) { logged.count { it.endsWith("tick") } })
  }

  @Test
  fun eachSlotRunsOnlyItsOwnLenses() {
    lens("a-popup", """{ "slot": "popup" }""", textLens("popup"))
    lens("b-right", """{ "slot": "right" }""", textLens("right"))
    val right = runtime(LensSlot.RIGHT).apply { start() }
    val popup = runtime(LensSlot.POPUP).apply { start() }
    right.await { it.text() == "right" }

    selected.value = "b-right"
    val refused = popup.await { it?.error != null }
    assertEquals("b-right", refused?.id)
    assertNull(refused?.tree)

    selected.value = "a-popup"
    popup.await { it.text() == "popup" }
    assertEquals("right", right.panel.value.text())
  }

  @Test
  fun anotherPopupStartsWithoutTheLastOnesTree() {
    lens("first", """{ "slot": "popup" }""", textLens("first"))
    lens("second", """{ "slot": "popup" }""", """nikol.register({ start() { nikol.timer.after(300, "x"); }, event() {}, render() { return nikol.ui.text("second"); } });""")
    val popup = runtime(LensSlot.POPUP).apply { start() }
    selected.value = "first"
    popup.await { it.text() == "first" }
    selected.value = "second"
    val switched = popup.await { it?.id == "second" }
    assertTrue(switched.text() != "first", "the second popup showed the first one's tree")
  }

  @Test
  fun keysReachTheLensInTheOrderPressed() {
    lens(
      "keys",
      """{ "slot": "popup" }""",
      """
      let pressed = "";
      nikol.register({
        event(name, payload) { if (name === "key") pressed += (payload.shift ? "S-" : "") + payload.key + " "; },
        render() { return nikol.ui.text(pressed.trim()); },
      });
      """,
    )
    val popup = runtime(LensSlot.POPUP).apply { start() }
    selected.value = "keys"
    popup.await { it.text() == "" }
    for (key in listOf("down", "down", "up")) popup.key(JsonObject(mapOf("key" to JsonPrimitive(key))))
    popup.key(JsonObject(mapOf("key" to JsonPrimitive("r"), "shift" to JsonPrimitive(true))))
    popup.await { it.text() == "down down up S-r" }
  }

  @Test
  fun onlyAPopupCanCloseAPopup() {
    val closing = """nikol.register({ start() { nikol.popup.close(); }, render() { return nikol.ui.text("x"); } });"""
    lens("a-right", """{ "slot": "right" }""", closing)
    lens("b-popup", """{ "slot": "popup" }""", closing)
    val right = runtime(LensSlot.RIGHT).apply { start() }
    right.await { it.text() == "x" }
    right.awaitQueued()
    assertEquals(emptyList(), synchronized(commands) { commands.toList() })

    val popup = runtime(LensSlot.POPUP).apply { start() }
    selected.value = "b-popup"
    waitFor { synchronized(commands) { commands.isNotEmpty() } }
    assertEquals(listOf("lens.popup.close"), synchronized(commands) { commands.toList() })
  }

  @Test
  fun aProgramsEndComesBackAsAnEvent() {
    lens(
      "runner",
      """{ "slot": "popup", "permissions": { "exec": { "echo": { "program": "echo", "args": "*" } } } }""",
      """
      let shown = "waiting";
      nikol.register({
        start() { nikol.exec("echo", ["hi there"], { id: "hello" }); },
        event(name, payload) { if (name === "exec") shown = payload.id + ":" + payload.code + ":" + payload.stdout.trim(); },
        render() { return nikol.ui.text(shown); },
      });
      """,
    )
    val popup = runtime(LensSlot.POPUP).apply { start() }
    selected.value = "runner"
    popup.await { it.text() == "hello:0:hi there" }
  }

  @Test
  fun closingAPopupStopsItsPrograms() {
    // A FIFO rather than a file: its read waits until the program writes, where a file would have to be checked again until it appears.
    val marker = home.resolve("pid").also { path ->
      check(ProcessBuilder("mkfifo", path.toString()).start().onExit().get(5, TimeUnit.SECONDS).exitValue() == 0) { "mkfifo failed" }
    }
    lens(
      "sleeper",
      """{ "slot": "popup", "permissions": { "exec": { "sh": { "program": "sh", "args": "*" } } } }""",
      """nikol.register({ start() { nikol.exec("sh", ["-c", "echo $$ > '$marker'; exec sleep 30"], { id: "s", timeout: 60000 }); }, render() { return nikol.ui.text("x"); } });""",
    )
    val popup = runtime(LensSlot.POPUP).apply { start() }
    selected.value = "sleeper"
    val read = CompletableFuture<String>()
    // A thread of its own rather than the common pool, which a read that never ends would hold for the rest of the run.
    thread(name = "fifo-read", isDaemon = true) { val _ = runCatching { Files.readString(marker) }.fold(read::complete, read::completeExceptionally) }
    val pid = read.get(10, TimeUnit.SECONDS).trim().toLong()
    selected.value = null
    popup.await { it == null }
    ProcessHandle.of(pid).ifPresent { it.onExit().get(10, TimeUnit.SECONDS) }
  }

  @Test
  fun listsThePopupLensesByFolderName() {
    lens("containers", """{ "name": "Containers", "slot": "popup" }""", textLens("x"))
    lens("timeline", """{ "slot": "right" }""", textLens("x"))
    lens("off", """{ "slot": "popup", "enabled": false }""", textLens("x"))
    val popup = runtime(LensSlot.POPUP).apply { start() }
    runBlocking { withTimeout(10_000) { popup.popupLenses.first { it.isNotEmpty() } } }
    assertEquals(listOf(ListedLens("containers", "Containers")), popup.popupLenses.value)
  }

  @Test
  fun aManifestLargerThanTheLimitIsSkipped() {
    lens("big", """{ "slot": "popup", "name": "Big" """ + " ".repeat(MAX_MANIFEST_BYTES.toInt()) + "}", textLens("x"))
    lens("containers", """{ "name": "Containers", "slot": "popup" }""", textLens("x"))
    val popup = runtime(LensSlot.POPUP).apply { start() }
    runBlocking { withTimeout(10_000) { popup.popupLenses.first { it.isNotEmpty() } } }
    assertEquals(listOf(ListedLens("containers", "Containers")), popup.popupLenses.value)
  }

  @Test
  fun aButtonsSvgIconIsReadFromTheLensFolderAndFollowsItsChanges() {
    lens("inbox", """{ "slot": "popup", "button": { "icon": "inbox.svg", "label": "Inbox" } }""", textLens("x"))
    write(lenses.resolve("inbox/inbox.svg"), "<svg/>")
    val popup = runtime(LensSlot.POPUP).apply { start() }
    runBlocking { withTimeout(10_000) { popup.popupLenses.first { it.firstOrNull()?.button?.svg == "<svg/>" } } }
    write(lenses.resolve("inbox/inbox.svg"), "<svg></svg>")
    runBlocking { withTimeout(10_000) { popup.popupLenses.first { it.firstOrNull()?.button?.svg == "<svg></svg>" } } }
  }

  @Test
  fun aTreesSvgIconIsReadFromTheLensFolder() {
    lens("inbox", """{ "slot": "popup" }""", """nikol.register({ render() { return nikol.ui.icon("check.svg"); } });""")
    write(lenses.resolve("inbox/check.svg"), "<svg/>")
    val popup = runtime(LensSlot.POPUP).apply { start() }
    selected.value = "inbox"
    assertEquals("<svg/>", (popup.await { it?.tree != null }?.tree as? LensNode.Icon)?.svg)
  }

  @Test
  fun thePopupLeftForAnotherLetsItsTerminalsGo() {
    val retained = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()
    val terminals = object : TerminalHost {
      override fun retain(lens: String, ids: Set<String>, onStarted: (id: String, tty: String) -> Unit) {
        retained[lens] = ids
        changes.changed()
      }
    }
    lens("first", """{ "name": "First", "slot": "popup", "permissions": { "exec": { "sh": { "program": "sh", "args": "*" } } } }""", """nikol.register({ render() { return nikol.ui.column([nikol.ui.text("first"), nikol.ui.terminal("screen")]); } });""")
    lens("second", """{ "name": "Second", "slot": "popup" }""", textLens("second"))
    val popup = LensRuntime(lenses, LensFiles(home), states, { _, _ -> }, log = ::logLine, slot = LensSlot.POPUP, selected = selected, terminals = terminals)
      .also { runtimes += it }
      .apply { start() }
    selected.value = "first"
    popup.await { it.text() == null && it?.id == "first" && it.tree != null }
    waitFor { retained["first"] == setOf("screen") }
    selected.value = "second"
    popup.await { it.text() == "second" }
    waitFor { retained["first"] == emptySet<String>() }
  }

  @Test
  fun anEditedManifestIsReadAgain() {
    lens("containers", """{ "name": "Containers", "slot": "popup" }""", textLens("open"))
    val popup = runtime(LensSlot.POPUP).apply { start() }
    runBlocking { withTimeout(10_000) { popup.popupLenses.first { lenses -> lenses.map { it.name } == listOf("Containers") } } }
    write(lenses.resolve("containers/manifest.json"), """{ "name": "Docker", "slot": "popup" }""")
    runBlocking { withTimeout(10_000) { popup.popupLenses.first { lenses -> lenses.map { it.name } == listOf("Docker") } } }
  }
}
