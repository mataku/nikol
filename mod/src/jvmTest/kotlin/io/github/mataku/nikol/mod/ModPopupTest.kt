package io.github.mataku.nikol.mod

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModPopupTest {
  private val root: Path = Files.createTempDirectory("nikol-mod-popup")
  private val home: Path = root.resolve("home").createDirectories()
  private val mods: Path = root.resolve("mods").createDirectories()
  private val commands = mutableListOf<String>()
  private val logged = mutableListOf<String>()
  private val states = MutableStateFlow(ModState(emptyList(), focused = true))
  private val selected = MutableStateFlow<String?>(null)
  private val runtimes = mutableListOf<ModRuntime>()
  private var tick = 1_000_000L

  private fun runtime(slot: ModSlot): ModRuntime = ModRuntime(
    mods,
    ModFiles(home),
    states,
    { name, _ -> synchronized(commands) { commands += name } },
    log = { synchronized(logged) { logged += it } },
    slot = slot,
    selected = if (slot == ModSlot.POPUP) selected else null,
  ).also { runtimes += it }

  @AfterTest
  fun cleanUp() {
    runtimes.forEach { it.close() }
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

  private fun textMod(text: String) = """nikol.register({ render() { return nikol.ui.text("$text"); } });"""

  private fun ModRuntime.await(predicate: (ModPanel?) -> Boolean): ModPanel? = try {
    runBlocking { withTimeout(10_000) { panel.first(predicate) } }
  } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
    throw AssertionError("panel stayed ${panel.value}; logged ${synchronized(logged) { logged.toList() }}", e)
  }

  private fun ModPanel?.text(): String? = (this?.tree as? ModNode.Text)?.text

  private fun waitFor(condition: () -> Boolean) = runBlocking { withTimeout(10_000) { while (!condition()) delay(10) } }

  @Test
  fun aPopupModRunsOnlyWhileItIsOpen() {
    mod("containers", """{ "name": "Containers", "slot": "popup", "popup": { "width": 860 } }""", textMod("open"))
    val popup = runtime(ModSlot.POPUP).apply { start() }
    waitFor { popup.checks > 0 }
    assertNull(popup.panel.value)

    selected.value = "containers"
    val shown = popup.await { it.text() == "open" }
    assertEquals("containers", shown?.id)
    assertEquals(ModPopup(width = 860), shown?.popup)

    selected.value = null
    popup.await { it == null }
  }

  // A popup has the keyboard from the moment it opens, so its field may show in the first tree.
  @Test
  fun aPopupsTextFieldShowsFromTheStartAndSendsWhatIsTyped() {
    mod(
      "history",
      """{ "slot": "popup" }""",
      """
      let typed = "";
      nikol.register({
        event(name, payload) { if (name === "change") typed = payload.id + ":" + payload.text; },
        render() { return nikol.ui.column([nikol.ui.textField("q", "", { placeholder: "Search" }), nikol.ui.text(typed)]); },
      });
      """,
    )
    val popup = runtime(ModSlot.POPUP).apply { start() }
    selected.value = "history"
    val shown = popup.await { (it?.tree as? ModNode.Column)?.children?.firstOrNull() is ModNode.TextField }
    assertEquals(ModNode.TextField("q", "", "Search"), (shown?.tree as ModNode.Column).children.first())
    popup.change("q", "n")
    popup.change("q", "ni")
    popup.change("q", "nikol")
    popup.await { ((it?.tree as? ModNode.Column)?.children?.getOrNull(1) as? ModNode.Text)?.text == "q:nikol" }
  }

  @Test
  fun aClosedPopupGetsNoMoreTimers() {
    mod(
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
    val popup = runtime(ModSlot.POPUP).apply { start() }
    selected.value = "ticker"
    waitFor { synchronized(logged) { logged.any { it.endsWith("tick") } } }
    selected.value = null
    popup.await { it == null }
    popup.awaitQueued()
    val before = synchronized(logged) { logged.size }
    // Twice the mod's 125 ms timer: a timer still set would have fired by then.
    Thread.sleep(250)
    assertEquals(before, synchronized(logged) { logged.size })
  }

  @Test
  fun eachSlotRunsOnlyItsOwnMods() {
    mod("a-popup", """{ "slot": "popup" }""", textMod("popup"))
    mod("b-right", """{ "slot": "right" }""", textMod("right"))
    val right = runtime(ModSlot.RIGHT).apply { start() }
    val popup = runtime(ModSlot.POPUP).apply { start() }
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
    mod("first", """{ "slot": "popup" }""", textMod("first"))
    mod("second", """{ "slot": "popup" }""", """nikol.register({ start() { nikol.timer.after(300, "x"); }, event() {}, render() { return nikol.ui.text("second"); } });""")
    val popup = runtime(ModSlot.POPUP).apply { start() }
    selected.value = "first"
    popup.await { it.text() == "first" }
    selected.value = "second"
    val switched = popup.await { it?.id == "second" }
    assertTrue(switched.text() != "first", "the second popup showed the first one's tree")
  }

  @Test
  fun keysReachTheModInTheOrderPressed() {
    mod(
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
    val popup = runtime(ModSlot.POPUP).apply { start() }
    selected.value = "keys"
    popup.await { it.text() == "" }
    for (key in listOf("down", "down", "up")) popup.key(JsonObject(mapOf("key" to JsonPrimitive(key))))
    popup.key(JsonObject(mapOf("key" to JsonPrimitive("r"), "shift" to JsonPrimitive(true))))
    popup.await { it.text() == "down down up S-r" }
  }

  @Test
  fun onlyAPopupCanCloseAPopup() {
    val closing = """nikol.register({ start() { nikol.popup.close(); }, render() { return nikol.ui.text("x"); } });"""
    mod("a-right", """{ "slot": "right" }""", closing)
    mod("b-popup", """{ "slot": "popup" }""", closing)
    val right = runtime(ModSlot.RIGHT).apply { start() }
    right.await { it.text() == "x" }
    right.awaitQueued()
    assertEquals(emptyList(), synchronized(commands) { commands.toList() })

    val popup = runtime(ModSlot.POPUP).apply { start() }
    selected.value = "b-popup"
    waitFor { synchronized(commands) { commands.isNotEmpty() } }
    assertEquals(listOf("mod.popup.close"), synchronized(commands) { commands.toList() })
  }

  @Test
  fun aProgramsEndComesBackAsAnEvent() {
    mod(
      "runner",
      """{ "slot": "popup" }""",
      """
      let shown = "waiting";
      nikol.register({
        start() { nikol.exec("hello", "echo", ["hi there"]); },
        event(name, payload) { if (name === "exec") shown = payload.id + ":" + payload.code + ":" + payload.stdout.trim(); },
        render() { return nikol.ui.text(shown); },
      });
      """,
    )
    val popup = runtime(ModSlot.POPUP).apply { start() }
    selected.value = "runner"
    popup.await { it.text() == "hello:0:hi there" }
  }

  @Test
  fun closingAPopupStopsItsPrograms() {
    val marker = home.resolve("pid")
    mod(
      "sleeper",
      """{ "slot": "popup" }""",
      """nikol.register({ start() { nikol.exec("s", "sh", ["-c", "echo $$ > '$marker'; exec sleep 30"], { timeout: 60000 }); }, render() { return nikol.ui.text("x"); } });""",
    )
    val popup = runtime(ModSlot.POPUP).apply { start() }
    selected.value = "sleeper"
    waitFor { Files.exists(marker) && Files.readString(marker).isNotBlank() }
    val pid = Files.readString(marker).trim().toLong()
    selected.value = null
    popup.await { it == null }
    waitFor { ProcessHandle.of(pid).map { !it.isAlive }.orElse(true) }
  }

  @Test
  fun listsThePopupModsByFolderName() {
    mod("containers", """{ "name": "Containers", "slot": "popup" }""", textMod("x"))
    mod("timeline", """{ "slot": "right" }""", textMod("x"))
    mod("off", """{ "slot": "popup", "enabled": false }""", textMod("x"))
    val popup = runtime(ModSlot.POPUP).apply { start() }
    runBlocking { withTimeout(10_000) { popup.popupMods.first { it.isNotEmpty() } } }
    assertEquals(listOf(ListedMod("containers", "Containers")), popup.popupMods.value)
  }

  @Test
  fun aManifestLargerThanTheLimitIsSkipped() {
    mod("big", """{ "slot": "popup", "name": "Big" """ + " ".repeat(MAX_MANIFEST_BYTES.toInt()) + "}", textMod("x"))
    mod("containers", """{ "name": "Containers", "slot": "popup" }""", textMod("x"))
    val popup = runtime(ModSlot.POPUP).apply { start() }
    runBlocking { withTimeout(10_000) { popup.popupMods.first { it.isNotEmpty() } } }
    assertEquals(listOf(ListedMod("containers", "Containers")), popup.popupMods.value)
  }

  @Test
  fun aButtonsSvgIconIsReadFromTheModsFolderAndFollowsItsChanges() {
    mod("inbox", """{ "slot": "popup", "button": { "icon": "inbox.svg", "label": "Inbox" } }""", textMod("x"))
    write(mods.resolve("inbox/inbox.svg"), "<svg/>")
    val popup = runtime(ModSlot.POPUP).apply { start() }
    runBlocking { withTimeout(10_000) { popup.popupMods.first { it.firstOrNull()?.button?.svg == "<svg/>" } } }
    write(mods.resolve("inbox/inbox.svg"), "<svg></svg>")
    runBlocking { withTimeout(10_000) { popup.popupMods.first { it.firstOrNull()?.button?.svg == "<svg></svg>" } } }
  }

  @Test
  fun aTreesSvgIconIsReadFromTheModsFolder() {
    mod("inbox", """{ "slot": "popup" }""", """nikol.register({ render() { return nikol.ui.icon("check.svg"); } });""")
    write(mods.resolve("inbox/check.svg"), "<svg/>")
    val popup = runtime(ModSlot.POPUP).apply { start() }
    selected.value = "inbox"
    assertEquals("<svg/>", (popup.await { it?.tree != null }?.tree as? ModNode.Icon)?.svg)
  }

  @Test
  fun thePopupLeftForAnotherLetsItsTerminalsGo() {
    val retained = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()
    val terminals = object : TerminalHost {
      override fun retain(mod: String, ids: Set<String>, onStarted: (id: String, tty: String) -> Unit) {
        retained[mod] = ids
      }
    }
    mod("first", """{ "name": "First", "slot": "popup" }""", """nikol.register({ render() { return nikol.ui.column([nikol.ui.text("first"), nikol.ui.terminal("screen")]); } });""")
    mod("second", """{ "name": "Second", "slot": "popup" }""", textMod("second"))
    val popup = ModRuntime(mods, ModFiles(home), states, { _, _ -> }, log = { synchronized(logged) { logged += it } }, slot = ModSlot.POPUP, selected = selected, terminals = terminals)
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
    mod("containers", """{ "name": "Containers", "slot": "popup" }""", textMod("open"))
    val popup = runtime(ModSlot.POPUP).apply { start() }
    runBlocking { withTimeout(10_000) { popup.popupMods.first { mods -> mods.map { it.name } == listOf("Containers") } } }
    write(mods.resolve("containers/manifest.json"), """{ "name": "Docker", "slot": "popup" }""")
    runBlocking { withTimeout(10_000) { popup.popupMods.first { mods -> mods.map { it.name } == listOf("Docker") } } }
  }
}
