package io.github.mataku.nikol.mod

import kotlinx.coroutines.flow.MutableSharedFlow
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
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ModRuntimeTest {
  private val root: Path = Files.createTempDirectory("nikol-mod-runtime")
  private val home: Path = root.resolve("home").createDirectories()
  private val mods: Path = root.resolve("mods").createDirectories()
  private val notes: Path = home.resolve("notes").createDirectories()
  private val commands = mutableListOf<Pair<String, String>>()
  private val states = MutableStateFlow(ModState(emptyList(), focused = true))
  private val logged = mutableListOf<String>()
  private val runtime = ModRuntime(mods, ModFiles(home), states, { name, args -> synchronized(commands) { commands += name to args } }, log = { synchronized(logged) { logged += it } })
  private var tick = 1_000_000L

  @AfterTest
  fun cleanUp() {
    runtime.close()
    root.toFile().deleteRecursively()
  }

  // File times are set by hand: two writes in the same millisecond would look like no change.
  private fun write(file: Path, text: String) {
    file.parent.createDirectories()
    file.writeText(text)
    Files.setLastModifiedTime(file, FileTime.fromMillis(tick++ * 1000))
  }

  private fun mod(source: String) {
    write(mods.resolve("note/manifest.json"), """{ "name": "Note", "slot": "right" }""")
    write(mods.resolve("note/main.js"), source)
  }

  private val noteMod = """
    var text = null;
    const reload = () => { text = nikol.readTextFile("~/notes/today.txt"); };
    nikol.register({
      start() { nikol.watchFolder("~/notes"); reload(); },
      event(name, payload) {
        if (name === "folder") reload();
        if (name === "click") nikol.run("tab.select", { id: Number(payload.id) });
      },
      render() { return text === null ? null : nikol.ui.button("7", [nikol.ui.text(text)]); },
    });
  """

  private fun awaitPanel(predicate: (ModPanel?) -> Boolean): ModPanel? = try {
    runBlocking { withTimeout(10_000) { runtime.panel.first(predicate) } }
  } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
    throw AssertionError("panel stayed ${runtime.panel.value}; logged ${synchronized(logged) { logged.toList() }}", e)
  }

  private fun ModPanel?.text(): String? = ((this?.tree as? ModNode.Button)?.children?.single() as? ModNode.Text)?.text

  // A notice answers what the user did, one for each click or key, so that a mod cannot fill the window with notices.
  @Test
  fun aNoticeIsShownOnlyAsTheAnswerToAClickOncePerClickWithItsTextCleanedAndCut() {
    val notices = mutableListOf<Pair<String, String>>()
    val noticing = ModRuntime(
      mods,
      ModFiles(home),
      states,
      { _, _ -> },
      log = { synchronized(logged) { logged += it } },
      showNotice = { name, text -> synchronized(notices) { notices += name to text } },
    )
    try {
      mod(
        """
          nikol.register({
            start() { nikol.notice.show("on start"); },
            event(name, payload) {
              if (name !== "click") return;
              nikol.notice.show(payload.id === "b" ? "Copied\u202e" : "x".repeat(5000000));
              nikol.notice.show("again");
            },
            render() { return nikol.ui.button("b", [nikol.ui.text("ready")]); },
          });
        """,
      )
      noticing.start()
      runBlocking { withTimeout(10_000) { noticing.panel.first { it?.tree != null } } }
      noticing.click("b")
      noticing.click("long")
      runBlocking { withTimeout(10_000) { while (synchronized(notices) { notices.size } < 2) kotlinx.coroutines.delay(10) } }
      noticing.click("b")
      runBlocking { withTimeout(10_000) { while (synchronized(notices) { notices.size } < 3) kotlinx.coroutines.delay(10) } }
      val shown = synchronized(notices) { notices.toList() }
      assertEquals(listOf("Copied", "x".repeat(200), "Copied"), shown.map { it.second })
      assertEquals("Note", shown[0].first)
      assertTrue(synchronized(logged) { logged.any { "runs only while the mod handles a click or a key" in it } })
    } finally {
      noticing.close()
    }
  }

  @Test
  fun showsWhatTheModDrawsAndFollowsItsFiles() {
    write(notes.resolve("today.txt"), "first")
    mod(noteMod)
    runtime.start()

    awaitPanel { it.text() == "first" }
    runBlocking { withTimeout(10_000) { while (notes.toRealPath() !in runtime.watchedFolders) kotlinx.coroutines.delay(10) } }
    write(notes.resolve("today.txt"), "second")
    awaitPanel { it.text() == "second" }
  }

  @Test
  fun aSwitchIsFlippedByTheModOnItsClick() {
    mod(
      """
        let on = false;
        nikol.register({
          event(name, payload) { if (name === "click" && payload.id === "sound") on = !on; },
          render() { return nikol.ui.switch("sound", on); },
        });
      """,
    )
    runtime.start()

    awaitPanel { it?.tree == ModNode.Switch("sound", on = false) }
    runtime.click("sound")
    awaitPanel { it?.tree == ModNode.Switch("sound", on = true) }
  }

  @Test
  fun aDisclosureIsOpenedByTheModOnItsClick() {
    mod(
      """
        let open = false;
        nikol.register({
          event(name, payload) { if (name === "click" && payload.id === "plan") open = !open; },
          render() { return nikol.ui.disclosure("plan", open, [nikol.ui.text("Refactor")]); },
        });
      """,
    )
    runtime.start()

    awaitPanel { it?.tree == ModNode.Disclosure("plan", open = false, listOf(ModNode.Text("Refactor"))) }
    runtime.click("plan")
    awaitPanel { it?.tree == ModNode.Disclosure("plan", open = true, listOf(ModNode.Text("Refactor"))) }
  }

  @Test
  fun tabsAreChangedByTheModOnTheirSelectEvent() {
    mod(
      """
        let shown = "all";
        nikol.register({
          event(name, payload) { if (name === "select" && payload.id === "filter") shown = payload.item; },
          render() { return nikol.ui.tabs("filter", shown, [{ id: "all", label: "All" }, { id: "unread", label: "Unread" }]); },
        });
      """,
    )
    runtime.start()

    val items = listOf(ModNode.Choice("all", "All"), ModNode.Choice("unread", "Unread"))
    awaitPanel { it?.tree == ModNode.Tabs("filter", "all", items) }
    runtime.input.select("filter", "unread")
    awaitPanel { it?.tree == ModNode.Tabs("filter", "unread", items) }
  }

  @Test
  fun aSliderTellsTheModItsValueAsAChange() {
    mod(
      """
        let value = 0;
        nikol.register({
          event(name, payload) { if (name === "change" && payload.id === "size") value = payload.value; },
          render() { return nikol.ui.slider("size", value, { min: 0, max: 50, step: 5 }); },
        });
      """,
    )
    runtime.start()

    awaitPanel { it?.tree == ModNode.Slider("size", 0, min = 0, max = 50, step = 5) }
    runtime.input.change("size", 10)
    runtime.input.change("size", 35)
    awaitPanel { it?.tree == ModNode.Slider("size", 35, min = 0, max = 50, step = 5) }
  }

  @Test
  fun aValueLeftWaitingOnOneSliderReachesTheModWhenAnotherMoves() {
    mod(
      """
        const values = { a: 0, b: 0 };
        nikol.register({
          event(name, payload) { if (name === "change") values[payload.id] = payload.value; },
          render() { return nikol.ui.column([nikol.ui.slider("a", values.a), nikol.ui.slider("b", values.b)]); },
        });
      """,
    )
    runtime.start()

    awaitPanel { it?.tree == ModNode.Column(listOf(ModNode.Slider("a", 0), ModNode.Slider("b", 0))) }
    runtime.input.change("a", 10)
    runtime.input.change("b", 20)
    awaitPanel { it?.tree == ModNode.Column(listOf(ModNode.Slider("a", 10), ModNode.Slider("b", 20))) }
  }

  @Test
  fun aPanelCarriesItsHeaderAndBody() {
    mod("""nikol.register({ render() { return nikol.ui.panel({ header: [nikol.ui.switch("sound", true)], body: nikol.ui.text("x") }); } });""")
    runtime.start()

    awaitPanel { it?.tree == ModNode.Panel(listOf(ModNode.Switch("sound", on = true)), ModNode.Text("x")) }
  }

  @Test
  fun aMarkdownTextIsCutBeforeTheReplyLimit() {
    mod("""nikol.register({ render() { return nikol.ui.markdown("doc", "# a\n".repeat(400000)); } });""")
    runtime.start()

    val tree = awaitPanel { it?.tree is ModNode.Markdown }?.tree as ModNode.Markdown
    assertEquals(MAX_MARKDOWN_CHARS, tree.text.length)
    assertTrue(tree.cut)
  }

  @Test
  fun aBrokenSaveKeepsTheLastTreeAndShowsTheError() {
    write(notes.resolve("today.txt"), "kept")
    mod(noteMod)
    runtime.start()
    awaitPanel { it.text() == "kept" }

    mod("nikol.register({")
    val broken = awaitPanel { it?.error != null }
    assertEquals("kept", broken.text())

    mod(noteMod)
    awaitPanel { it?.error == null && it.text() == "kept" }
  }

  @Test
  fun aModThatFailsToLoadIsNotTriedAgainUntilItChanges() {
    mod("nikol.register({")
    runtime.start()
    val failed = awaitPanel { it?.error != null }
    assertTrue(failed?.isShown == false, "a mod without a tree opened the panel")
    assertTrue(synchronized(logged) { logged.single().startsWith("Note: ") }, synchronized(logged) { logged.toString() })
    runBlocking { withTimeout(10_000) { while (runtime.checks == 0) kotlinx.coroutines.delay(10) } }
    val attempts = runtime.loadAttempts
    val checks = runtime.checks
    write(mods.resolve("unrelated.txt"), "x")
    runBlocking { withTimeout(10_000) { while (runtime.checks == checks) kotlinx.coroutines.delay(10) } }
    assertEquals(attempts, runtime.loadAttempts)

    write(notes.resolve("today.txt"), "fixed")
    mod(noteMod)
    awaitPanel { it.text() == "fixed" }
  }

  @Test
  fun aClickRunsTheCommandTheModAsksFor() {
    write(notes.resolve("today.txt"), "click me")
    mod(noteMod)
    runtime.start()
    awaitPanel { it.text() == "click me" }

    runtime.click("7")
    runBlocking { withTimeout(10_000) { while (synchronized(commands) { commands.isEmpty() }) kotlinx.coroutines.delay(10) } }
    assertEquals(listOf("tab.select" to """{"id":7}"""), synchronized(commands) { commands.toList() })
  }

  // A command asked for while the mod answers a click, a menu item or a key goes the user's way, so that only those may close or rename.
  @Test
  fun aCommandAskedForWhileTheModAnswersTheUserIsMarkedAsTheUsers() {
    val user = mutableListOf<String>()
    val other = mutableListOf<String>()
    val running = ModRuntime(
      mods,
      ModFiles(home),
      states,
      { name, _ -> synchronized(other) { other += name } },
      log = { synchronized(logged) { logged += it } },
      runUserCommand = { name, _, _ -> synchronized(user) { user += name } },
    )
    try {
      mod(
        """
          nikol.register({
            start() { nikol.run("on.start"); },
            event(name, payload) {
              if (name === "click") nikol.run("on.click");
              if (name === "menu") nikol.run("on.menu." + payload.id + "." + payload.item);
            },
            render() { return nikol.ui.button("b", [nikol.ui.text("ready")]); },
          });
        """,
      )
      running.start()
      runBlocking { withTimeout(10_000) { running.panel.first { it?.tree != null } } }
      running.click("b")
      running.menu("b", "close")
      runBlocking { withTimeout(10_000) { while (synchronized(user) { user.size } < 2) kotlinx.coroutines.delay(10) } }

      assertEquals(listOf("on.click", "on.menu.b.close"), synchronized(user) { user.toList() })
      assertEquals(listOf("on.start"), synchronized(other) { other.toList() })
    } finally {
      running.close()
    }
  }

  // Each resume starts a coding agent, so a mod that loops over its rows on one click must not start one per row.
  @Test
  fun aClickResumesOneSessionAtMost() {
    val user = mutableListOf<String>()
    val running = ModRuntime(
      mods,
      ModFiles(home),
      states,
      { _, _ -> },
      log = { synchronized(logged) { logged += it } },
      runUserCommand = { name, args, mod -> synchronized(user) { user += "$mod $name $args" } },
    )
    try {
      mod(
        """
          nikol.register({
            event(name) { if (name === "click") { nikol.run("agent.resume", { n: 1 }); nikol.run("agent.resume", { n: 2 }); } },
            render() { return nikol.ui.button("b", [nikol.ui.text("ready")]); },
          });
        """,
      )
      running.start()
      runBlocking { withTimeout(10_000) { running.panel.first { it?.tree != null } } }
      running.click("b")
      running.click("b")
      runBlocking { withTimeout(10_000) { while (synchronized(user) { user.size } < 2) kotlinx.coroutines.delay(10) } }
      running.awaitQueued()
      assertEquals(listOf("""Note agent.resume {"n":1}""", """Note agent.resume {"n":1}"""), synchronized(user) { user.toList() })
    } finally {
      running.close()
    }
  }

  @Test
  fun aModWithNothingToShowHidesThePanel() {
    mod(noteMod)
    runtime.start()
    val panel = awaitPanel { it != null }
    assertNotNull(panel)
    assertTrue(!panel.isShown)
  }

  @Test
  fun aModImportsItsOwnFilesAndReloadsWhenOneChanges() {
    write(mods.resolve("note/lib/text.js"), """export const text = "from lib";""")
    mod(
      """
      import { register, ui } from "nikol";
      import { text } from "./lib/text.js";
      register({ render() { return ui.button("7", [ui.text(text)]); } });
      """,
    )
    runtime.start()
    awaitPanel { it.text() == "from lib" }
    // A change made before the folder is watched would go unseen, which is the test's race and not the runtime's.
    runBlocking { withTimeout(10_000) { while (mods.resolve("note/lib").toRealPath() !in runtime.watchedFolders) kotlinx.coroutines.delay(10) } }

    write(mods.resolve("note/lib/text.js"), """export const text = "changed";""")
    awaitPanel { it.text() == "changed" }
  }

  @Test
  fun anImportThroughALinkOutOfTheModsFolderFails() {
    write(root.resolve("outside/text.js"), """export const text = "outside";""")
    mods.resolve("note").createDirectories()
    Files.createSymbolicLink(mods.resolve("note/text.js"), root.resolve("outside/text.js"))
    mod(
      """
      import { register, ui } from "nikol";
      import { text } from "./text.js";
      register({ render() { return ui.button("7", [ui.text(text)]); } });
      """,
    )
    runtime.start()
    val failed = awaitPanel { it?.error != null }
    assertEquals(null, failed?.tree)
  }

  @Test
  fun aModWaitsOnAtMostSixtyFourTimersAtOnce() {
    mod(
      """
      let fired = 0;
      nikol.register({
        start() { for (let i = 0; i < 100; i++) nikol.timer.after(0, "t"); },
        event(name) { if (name === "timer") fired++; },
        render() { return nikol.ui.button("7", [nikol.ui.text(String(fired))]); },
      });
      """,
    )
    runtime.start()
    awaitPanel { it.text() == "64" }
    // Twice the shortest timer the runtime allows (125 ms): any timer past the limit has fired by then.
    Thread.sleep(250)
    assertEquals("64", runtime.panel.value.text())
  }

  // The app's states arrive through a SharedFlow, which conflate hands over through a coroutine of its own; the first render must not show the empty state in their place.
  @Test
  fun theFirstRenderHasTheStateThatWasReady() {
    val ready = MutableSharedFlow<ModState>(replay = 1).apply { check(tryEmit(ModState(emptyList(), focused = false))) }
    val rendering = ModRuntime(mods, ModFiles(home), ready, { _, _ -> }, log = { synchronized(logged) { logged += it } })
    try {
      mod("""nikol.register({ render(state) { console.log("focused " + state.focused); return null; } });""")
      rendering.start()
      runBlocking { withTimeout(10_000) { while (synchronized(logged) { logged.isEmpty() }) kotlinx.coroutines.delay(10) } }
      assertEquals("Note: console: focused false", synchronized(logged) { logged.first() })
    } finally {
      rendering.close()
    }
  }

  @Test
  fun consoleLinesGoToTheLogWithTheModsName() {
    mod("""nikol.register({ render() { console.log("hello from the mod"); return null; } });""")
    runtime.start()
    runBlocking { withTimeout(10_000) { while (synchronized(logged) { logged.isEmpty() }) kotlinx.coroutines.delay(10) } }
    assertEquals("Note: console: hello from the mod", synchronized(logged) { logged.first() })
  }

  @Test
  fun aModStartsWithAStateOfTheDocumentedShape() {
    mod("""nikol.register({ render(state) { return nikol.ui.button("7", [nikol.ui.text(Array.isArray(state.workspaces) ? "workspaces" : "none")]); } });""")
    runtime.start()
    awaitPanel { it.text() == "workspaces" }
  }

  // A mod kept in a dotfiles repository is usually linked into the mods folder as a whole folder.
  @Test
  fun aLinkedModFolderReloadsWhenAFileInItsTargetChanges() {
    val target = root.resolve("dotfiles/note")
    write(target.resolve("manifest.json"), """{ "name": "Note", "slot": "right" }""")
    write(target.resolve("main.js"), """nikol.register({ render() { return nikol.ui.button("7", [nikol.ui.text("first")]); } });""")
    java.nio.file.Files.createSymbolicLink(mods.resolve("note"), target)
    runtime.start()
    awaitPanel { it.text() == "first" }
    runBlocking { withTimeout(10_000) { while (target.toRealPath() !in runtime.watchedFolders) kotlinx.coroutines.delay(10) } }

    write(target.resolve("main.js"), """nikol.register({ render() { return nikol.ui.button("7", [nikol.ui.text("second")]); } });""")
    awaitPanel { it.text() == "second" }
  }

  private val bundled: Path = root.resolve("bundled").createDirectories()

  private fun footerRuntime(): ModRuntime =
    ModRuntime(mods, ModFiles(home), states, { _, _ -> }, log = { synchronized(logged) { logged += it } }, slot = ModSlot.FOOTER, bundledDir = bundled)

  private fun footerMod(folder: Path, text: String, enabled: Boolean = true) {
    write(folder.resolve("manifest.json"), """{ "name": "Footer", "slot": "footer", "enabled": $enabled }""")
    write(folder.resolve("main.js"), """nikol.register({ render() { return nikol.ui.text("$text"); } });""")
  }

  private fun awaitText(runtime: ModRuntime, text: String?): ModPanel? = try {
    runBlocking { withTimeout(10_000) { runtime.panel.first { (it?.tree as? ModNode.Text)?.text == text } } }
  } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
    throw AssertionError("panel stayed ${runtime.panel.value}; logged ${synchronized(logged) { logged.toList() }}", e)
  }

  @Test
  fun aBundledModRunsWhenTheUserHasNoneForItsSlot() {
    footerMod(bundled.resolve("footer"), "bundled")
    footerRuntime().use { footer ->
      footer.start()
      assertEquals("bundled", (awaitText(footer, "bundled")?.tree as ModNode.Text).text)
    }
  }

  @Test
  fun theUsersModForTheSlotComesBeforeTheBundledOne() {
    footerMod(bundled.resolve("footer"), "bundled")
    footerMod(mods.resolve("mine"), "mine")
    footerRuntime().use { footer ->
      footer.start()
      awaitText(footer, "mine")
    }
  }

  @Test
  fun aDisabledFolderOfTheSameNameStopsTheBundledMod() {
    footerMod(bundled.resolve("footer"), "bundled")
    footerMod(mods.resolve("footer"), "off", enabled = false)
    footerRuntime().use { footer ->
      footer.start()
      runBlocking { withTimeout(10_000) { while (footer.checks == 0) kotlinx.coroutines.delay(10) } }
      assertEquals(null, footer.panel.value)
      assertEquals(0, footer.loadAttempts)
    }
  }

  @Test
  fun aMainThatLeadsOutOfTheModsFolderIsNotRead() {
    val outside = root.resolve("elsewhere.js").also { it.writeText("""nikol.register({ render() { return nikol.ui.text("outside"); } });""") }
    write(mods.resolve("note/manifest.json"), """{ "name": "Note", "slot": "right" }""")
    Files.createSymbolicLink(mods.resolve("note/main.js"), outside)
    runtime.start()
    val panel = awaitPanel { it?.error != null }
    assertTrue(panel?.error.orEmpty().startsWith("could not read main.js"), panel?.error)
  }

  @Test
  fun aMainThatIsAFifoIsNotOpened() {
    write(mods.resolve("note/manifest.json"), """{ "name": "Note", "slot": "right" }""")
    assertEquals(0, ProcessBuilder("mkfifo", mods.resolve("note/main.js").toString()).start().waitFor())
    runtime.start()
    assertTrue(awaitPanel { it?.error != null }?.error.orEmpty().startsWith("could not read main.js"))
  }
}
