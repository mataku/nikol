package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensSlot
import io.github.mataku.nikol.lens.core.MAX_DIFF_CHARS
import io.github.mataku.nikol.lens.core.MAX_MARKDOWN_CHARS
import kotlin.io.path.deleteRecursively
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LensRuntimeTest {
  private val root: Path = Files.createTempDirectory("nikol-lens-runtime")
  private val home: Path = root.resolve("home").createDirectories()
  private val lenses: Path = root.resolve("lenses").createDirectories()
  private val notes: Path = home.resolve("notes").createDirectories()
  private val commands = mutableListOf<Pair<String, String>>()
  private val stateFlow = MutableStateFlow(LensState(emptyList(), focused = true))
  private val states = stateFlow.map(::SharedLensState)
  private val logged = mutableListOf<String>()
  private val changes = Changes()
  private val runtime = LensRuntime(lenses, LensFiles(home), states, { name, args -> synchronized(commands) { commands += name to args }; changes.changed() }, log = ::logLine)
    .also { it.afterCheck = changes::changed }

  private fun logLine(line: String) {
    synchronized(logged) { logged += line }
    changes.changed()
  }
  private var tick = 1_000_000L

  @AfterTest
  fun cleanUp() {
    runtime.close()
    root.deleteRecursively()
  }

  // File times are set by hand: two writes in the same millisecond would look like no change.
  private fun write(file: Path, text: String) {
    file.parent.createDirectories()
    file.writeText(text)
    Files.setLastModifiedTime(file, FileTime.fromMillis(tick++ * 1000))
  }

  private fun lens(source: String, permissions: String? = null) {
    write(lenses.resolve("note/manifest.json"), """{ "name": "Note", "slot": "right"${permissions?.let { ", \"permissions\": $it" }.orEmpty()} }""")
    write(lenses.resolve("note/main.js"), source)
  }

  private val noteLens = """
    var text = null;
    const reload = () => { text = nikol.readTextFile("~/notes/today.txt"); };
    nikol.register({
      start() { nikol.watchFolder("~/notes"); reload(); },
      event(name) { if (name === "folder") reload(); },
      render() { return text === null ? null : nikol.ui.button("7", [nikol.ui.text(text)], { onClick: (payload) => nikol.run("tab.select", { id: Number(payload.id) }) }); },
    });
  """

  private fun awaitPanel(predicate: (LensPanel?) -> Boolean): LensPanel? = try {
    runBlocking { withTimeout(10_000) { runtime.panel.first(predicate) } }
  } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
    throw AssertionError("panel stayed ${runtime.panel.value}; logged ${synchronized(logged) { logged.toList() }}", e)
  }

  private fun LensPanel?.text(): String? = ((this?.tree as? LensNode.Button)?.children?.single() as? LensNode.Text)?.text

  // A notice answers what the user did, one for each click or key, so that a lens cannot fill the window with notices.
  @Test
  fun aNoticeIsShownOnlyAsTheAnswerToAClickOncePerClickWithItsTextCleanedAndCut() {
    val notices = mutableListOf<Pair<String, String>>()
    val noticing = LensRuntime(
      lenses,
      LensFiles(home),
      states,
      { _, _ -> },
      log = ::logLine,
      showNotice = { name, text -> synchronized(notices) { notices += name to text }; changes.changed() },
    )
    try {
      lens(
        """
          nikol.register({
            start() { nikol.notice.show("on start"); },
            render() {
              const onClick = (payload) => {
                nikol.notice.show(payload.id === "b" ? "Copied\u202e" : "x".repeat(10000));
                nikol.notice.show("again");
              };
              return nikol.ui.column([nikol.ui.button("b", [nikol.ui.text("ready")], { onClick }), nikol.ui.button("long", [], { onClick })]);
            },
          });
        """,
      )
      noticing.start()
      runBlocking { withTimeout(10_000) { noticing.panel.first { it?.tree != null } } }
      noticing.click("b")
      noticing.click("long")
      changes.await { synchronized(notices) { notices.size } >= 2 }
      noticing.click("b")
      changes.await { synchronized(notices) { notices.size } >= 3 }
      val shown = synchronized(notices) { notices.toList() }
      assertEquals(listOf("Copied", "x".repeat(200), "Copied"), shown.map { it.second })
      assertEquals("Note", shown[0].first)
      assertTrue(synchronized(logged) { logged.any { "runs only while the lens handles a click or a key" in it } })
    } finally {
      noticing.close()
    }
  }

  @Test
  fun showsWhatTheLensDrawsAndFollowsItsFiles() {
    write(notes.resolve("today.txt"), "first")
    lens(noteLens)
    runtime.start()

    awaitPanel { it.text() == "first" }
    changes.await { notes.toRealPath() in runtime.watchedFolders }
    write(notes.resolve("today.txt"), "second")
    awaitPanel { it.text() == "second" }
  }

  // The footer follows the repository of the tab shown: without a way to let one go, the ninth it came to was not watched, and its branch stopped following.
  @Test
  fun aFolderLetGoIsNoLongerWatchedAndMakesRoomForAnother() {
    val folders = (1..9).map { home.resolve("w$it").createDirectories().toRealPath() }
    lens(
      """
      nikol.register({
        start() { for (let i = 1; i <= 9; i++) nikol.watchFolder("~/w" + i); nikol.timer.after(125, "go"); },
        event(name) { if (name === "timer") { nikol.unwatchFolder("~/w2"); nikol.watchFolder("~/w9"); } },
        render() { return null; },
      });
      """,
    )
    runtime.start()
    changes.await { folders.last() in runtime.watchedFolders }
    // filter rather than minus: a Path is an Iterable of its parts, which minus would take away one by one.
    assertEquals(folders.filter { it != folders[1] }.toSet(), runtime.watchedFolders intersect folders.toSet())
  }

  // A worktree removed while the footer showed it: its folder no longer resolves, and left watched it would keep one of the eight for good.
  @Test
  fun aFolderThatIsGoneIsLetGoToo() {
    val gone = home.resolve("gone").createDirectories().toRealPath()
    val kept = home.resolve("kept").createDirectories().toRealPath()
    lens(
      """
      nikol.register({
        start() { nikol.watchFolder("~/gone"); nikol.watchFolder("~/kept"); },
        event(name) { if (name === "folder") nikol.unwatchFolder("~/gone"); },
        render() { return null; },
      });
      """,
    )
    runtime.start()
    changes.await { gone in runtime.watchedFolders && kept in runtime.watchedFolders }
    gone.deleteRecursively()
    write(kept.resolve("note.txt"), "changed")
    changes.await { gone !in runtime.watchedFolders }
    assertTrue(kept in runtime.watchedFolders)
  }

  // A change only in a folder the lens watches compares that folder, and leaves the lenses unlisted and their folders unwalked.
  @Test
  fun aChangeInAWatchedFolderDoesNotListTheLensesAgain() {
    write(notes.resolve("today.txt"), "first")
    lens(noteLens)
    runtime.start()
    awaitPanel { it.text() == "first" }
    changes.await { notes.toRealPath() in runtime.watchedFolders }
    // Long enough for a late report of the lens's own files, written before the watch began: FSEvents can deliver it after the watch starts, and nothing says that it will not come.
    @Suppress("SleepCall") Thread.sleep(300)
    val listings = runtime.listings

    write(notes.resolve("today.txt"), "second")
    awaitPanel { it.text() == "second" }
    assertEquals(listings, runtime.listings)
  }

  // A side lens whose folder leaves the listing is closed, not unloaded; its terminals must end with it.
  @Test
  fun closingARuntimeLetsItsTerminalsGo() {
    val retained = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()
    val terminals = object : TerminalHost {
      override fun retain(lens: String, ids: Set<String>, onStarted: (id: String, tty: String) -> Unit) {
        retained[lens] = ids
        changes.changed()
      }
    }
    lens("""nikol.register({ render() { return nikol.ui.column([nikol.ui.text("t"), nikol.ui.terminal("screen")]); } });""", """{ "exec": { "sh": { "program": "sh", "args": "*" } } }""")
    val holding = LensRuntime(lenses, LensFiles(home), states, { _, _ -> }, log = ::logLine, terminals = terminals)
    holding.start()
    changes.await { retained["note"] == setOf("screen") }
    holding.close()
    changes.await { retained["note"] == emptySet<String>() }
  }

  @Test
  fun aLensRunsOnlyTheProgramsItsManifestNames() {
    lens(
      """
        let shown = [];
        nikol.register({
          start() { nikol.exec("echo", ["hi"]); nikol.exec("date", []); nikol.exec("/bin/echo", ["hi"], { id: "full" }); },
          event(name, payload) { if (name === "exec") shown.push(payload.id + ":" + payload.error); },
          render() { return nikol.ui.text(shown.sort().join(",")); },
        });
      """,
      """{ "exec": { "echo": { "program": "echo", "args": "*" } } }""",
    )
    runtime.start()
    awaitPanel { (it?.tree as? LensNode.Text)?.text == "date:permission-denied,echo:null,full:permission-denied" }
    // The log tells Nikol's refusal from a program that failed on its own.
    val lines = synchronized(logged) { logged.toList() }
    assertTrue(lines.any { "\"date\" is not in \"permissions.exec\"" in it }, lines.toString())
  }

  @Test
  fun aNamedCommandRunsWithTheParametersTheLensPasses() {
    lens(
      """
        let shown = [];
        nikol.register({
          start() {
            nikol.exec("say", { text: "a; b" });
            nikol.exec("say", {}, { id: "missing" });
            nikol.exec("say", ["x"], { id: "list" });
            nikol.exec("say", { text: "-n" }, { id: "option" });
            nikol.exec("echo", ["hi"], { id: "other" });
          },
          event(name, payload) { if (name === "exec") shown.push(payload.id + ":" + (payload.error ?? payload.command + " " + payload.params.text + " printed " + payload.stdout.trim())); },
          render() { return nikol.ui.text(shown.sort().join(",")); },
        });
      """,
      """{ "exec": { "say": { "program": "echo", "args": ["{text}"] } } }""",
    )
    runtime.start()
    awaitPanel { (it?.tree as? LensNode.Text)?.text == "list:invalid-params,missing:invalid-params,option:invalid-params,other:permission-denied,say:say a; b printed a; b" }
    val lines = synchronized(logged) { logged.toList() }
    assertTrue(lines.any { "\"say\" needs the parameter \"text\"" in it }, lines.toString())
  }

  @Test
  fun aListParameterTakesTheValuesTheLensPassesAsArguments() {
    lens(
      """
        let shown = "waiting";
        nikol.register({
          start() { nikol.exec("say", { words: ["a b", "c"] }); },
          event(name, payload) { if (name === "exec") shown = (payload.error ?? payload.stdout.trim()) + "|" + JSON.stringify(payload.params); },
          render() { return nikol.ui.text(shown); },
        });
      """,
      """{ "exec": { "say": { "program": "printf", "args": ["%s,", "{words...}"] } } }""",
    )
    runtime.start()
    awaitPanel { (it?.tree as? LensNode.Text)?.text == "a b,c,|{\"words\":[\"a b\",\"c\"]}" }
  }

  // Another tab's terminal would give the program the keys typed there.
  @Test
  fun aParameterMayNameOnlyATerminalOfTheLens() {
    val terminals = object : TerminalHost {
      val started = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

      override fun retain(lens: String, ids: Set<String>, onStarted: (id: String, tty: String) -> Unit) {
        started.retainAll(ids)
        ids.filter(started::add).forEach { onStarted(it, "/dev/ttys999") }
      }
    }
    lens(
      """
        let shown = [];
        nikol.register({
          event(name, payload) {
            if (name === "terminal") { nikol.exec("view", { tty: payload.tty }, { id: "own" }); nikol.exec("view", { tty: "/dev/ttys000" }, { id: "other" }); }
            if (name === "exec") shown.push(payload.id + ":" + (payload.error ?? payload.stdout.trim()));
          },
          render() { return nikol.ui.column([nikol.ui.text(shown.sort().join(",")), nikol.ui.terminal("screen")]); },
        });
      """,
      """{ "exec": { "view": { "program": "echo", "args": ["{tty}"] } } }""",
    )
    val holding = LensRuntime(lenses, LensFiles(home), states, { _, _ -> }, log = ::logLine, terminals = terminals)
    holding.start()
    runBlocking {
      withTimeout(10_000) {
        holding.panel.first { panel ->
          ((panel?.tree as? LensNode.Column)?.children?.firstOrNull() as? LensNode.Text)?.text == "other:invalid-params,own:/dev/ttys999"
        }
      }
    }
    holding.close()
  }

  @Test
  fun aLensThatNamesNoProgramMayNotShowATerminal() {
    val retained = java.util.concurrent.ConcurrentLinkedQueue<String>()
    val terminals = object : TerminalHost {
      override fun retain(lens: String, ids: Set<String>, onStarted: (id: String, tty: String) -> Unit) {
        retained += ids
      }
    }
    lens("""nikol.register({ render() { return nikol.ui.terminal("screen"); } });""")
    val holding = LensRuntime(lenses, LensFiles(home), states, { _, _ -> }, log = ::logLine, terminals = terminals)
    holding.start()
    val panel = runBlocking { withTimeout(10_000) { holding.panel.first { it?.error != null } } }
    assertNull(panel?.tree)
    assertTrue("permissions.exec" in panel?.error.orEmpty(), panel?.error)
    holding.close()
    assertTrue(retained.isEmpty(), retained.toString())
  }

  @Test
  fun aLensShowsAWebPageOnlyWhenItsManifestAllowsIt() {
    val page = """nikol.register({ render() { return nikol.ui.webview("page", { url: "https://example.com" }); } });"""
    lens(page)
    runtime.start()
    val refused = awaitPanel { it?.error != null }
    assertNull(refused?.tree)
    assertTrue("permissions.webview" in refused?.error.orEmpty(), refused?.error)
    lens(page, """{ "webview": true }""")
    awaitPanel { it?.tree is LensNode.WebView && it.error == null }
    // The page the version before showed goes with the permission.
    lens(page)
    awaitPanel { it?.tree == null && "permissions.webview" in it?.error.orEmpty() }
    // Also when the version without it draws nothing that could take the page's place.
    lens(page, """{ "webview": true }""")
    awaitPanel { it?.tree is LensNode.WebView && it.error == null }
    lens("""nikol.register({ render() { throw new Error("broken"); } });""")
    awaitPanel { it?.tree == null && "broken" in it?.error.orEmpty() }
  }

  @Test
  fun aSwitchIsFlippedByTheLensOnItsClick() {
    lens(
      """
        let on = false;
        nikol.register({
          render() { return nikol.ui.switch("sound", on, { onClick: () => { on = !on; } }); },
        });
      """,
    )
    runtime.start()

    awaitPanel { it?.tree == LensNode.Switch("sound", on = false) }
    runtime.click("sound")
    awaitPanel { it?.tree == LensNode.Switch("sound", on = true) }
  }

  @Test
  fun aDisclosureIsOpenedByTheLensOnItsClick() {
    lens(
      """
        let open = false;
        nikol.register({
          render() { return nikol.ui.disclosure("plan", open, [nikol.ui.text("Refactor")], { onClick: () => { open = !open; } }); },
        });
      """,
    )
    runtime.start()

    awaitPanel { it?.tree == LensNode.Disclosure("plan", open = false, listOf(LensNode.Text("Refactor"))) }
    runtime.click("plan")
    awaitPanel { it?.tree == LensNode.Disclosure("plan", open = true, listOf(LensNode.Text("Refactor"))) }
  }

  @Test
  fun aDisclosureTakesItsOptionsAfterItsChildren() {
    lens("""nikol.register({ render() { return nikol.ui.disclosure("plan", true, [], { padding: 4 }); } });""")
    runtime.start()

    awaitPanel { it?.tree == LensNode.Disclosure("plan", open = true, emptyList(), padding = 4) }
  }

  @Test
  fun tabsAreChangedByTheLensOnTheirSelectEvent() {
    lens(
      """
        let shown = "all";
        nikol.register({
          render() { return nikol.ui.tabs("filter", shown, [{ id: "all", label: "All" }, { id: "unread", label: "Unread" }], { onSelect: (payload) => { shown = payload.item; } }); },
        });
      """,
    )
    runtime.start()

    val items = listOf(LensNode.Choice("all", "All"), LensNode.Choice("unread", "Unread"))
    awaitPanel { it?.tree == LensNode.Tabs("filter", "all", items) }
    runtime.input.select("filter", "unread")
    awaitPanel { it?.tree == LensNode.Tabs("filter", "unread", items) }
  }

  @Test
  fun aSliderTellsTheLensItsValueAsAChange() {
    lens(
      """
        let value = 0;
        nikol.register({
          render() { return nikol.ui.slider("size", value, { min: 0, max: 50, step: 5, onChange: (payload) => { value = payload.value; } }); },
        });
      """,
    )
    runtime.start()

    awaitPanel { it?.tree == LensNode.Slider("size", 0, min = 0, max = 50, step = 5) }
    runtime.input.change("size", 10)
    runtime.input.change("size", 35)
    awaitPanel { it?.tree == LensNode.Slider("size", 35, min = 0, max = 50, step = 5) }
  }

  @Test
  fun aValueLeftWaitingOnOneSliderReachesTheLensWhenAnotherMoves() {
    lens(
      """
        const values = { a: 0, b: 0 };
        nikol.register({
          render() {
            const onChange = (payload) => { values[payload.id] = payload.value; };
            return nikol.ui.column([nikol.ui.slider("a", values.a, { onChange }), nikol.ui.slider("b", values.b, { onChange })]);
          },
        });
      """,
    )
    runtime.start()

    awaitPanel { it?.tree == LensNode.Column(listOf(LensNode.Slider("a", 0), LensNode.Slider("b", 0))) }
    runtime.input.change("a", 10)
    runtime.input.change("b", 20)
    awaitPanel { it?.tree == LensNode.Column(listOf(LensNode.Slider("a", 10), LensNode.Slider("b", 20))) }
  }

  @Test
  fun aMarkdownTextIsCutBeforeTheReplyLimit() {
    lens("""nikol.register({ render() { return nikol.ui.markdown("doc", "# a\n".repeat(400000)); } });""")
    runtime.start()

    val tree = awaitPanel { it?.tree is LensNode.Markdown }?.tree as LensNode.Markdown
    assertEquals(MAX_MARKDOWN_CHARS, tree.text.length)
    assertTrue(tree.cut)
  }

  @Test
  fun aDiffOfTabsAndControlCharactersIsCutAtALineBeforeTheReplyLimit() {
    lens("""nikol.register({ render() { return nikol.ui.diff("a.go", "+\t\t\u0001\u0002\n".repeat(200000)); } });""")
    runtime.start()

    val tree = awaitPanel { it?.tree is LensNode.Diff }?.tree as LensNode.Diff
    assertTrue(tree.cut)
    assertTrue(tree.text.endsWith("\n"), "cut at a line's end")
    assertTrue(Json.encodeToString(tree.text).length <= MAX_DIFF_CHARS, "${Json.encodeToString(tree.text).length} escaped characters")
    assertTrue(tree.text.length > MAX_DIFF_CHARS / 6 * 9 / 10, "kept ${tree.text.length} characters")
  }

  @Test
  fun aShortDiffIsKeptWhole() {
    lens("""nikol.register({ render() { return nikol.ui.diff("a.go", "@@ -1 +1 @@\n-a\n+b\n"); } });""")
    runtime.start()

    assertEquals(LensNode.Diff("a.go", "@@ -1 +1 @@\n-a\n+b\n"), awaitPanel { it?.tree is LensNode.Diff }?.tree)
  }

  // A lens says "the same tree" when its key did not change; one Nikol refused is asked for again, so that its error stays.
  @Test
  fun aTreeNikolRefusedStaysRefusedWhileTheLensSaysItIsTheSame() {
    lens("""nikol.register({ key: (state) => { console.log("state " + state.focused); return null; }, render() { return nikol.ui.webview("page", { url: "https://example.com" }); } });""")
    runtime.start()
    awaitPanel { "permissions.webview" in it?.error.orEmpty() }

    // States reach the lens in order, so once the second is logged the first has been answered and its answer shown.
    stateFlow.value = LensState(emptyList(), focused = false)
    changes.await { synchronized(logged) { logged.any { "state false" in it } } }
    stateFlow.value = LensState(emptyList(), focused = true)
    changes.await { synchronized(logged) { logged.count { "state true" in it } >= 2 } }

    val panel = runtime.panel.value
    assertNull(panel?.tree)
    assertTrue("permissions.webview" in panel?.error.orEmpty(), "$panel")
  }

  @Test
  fun aBrokenSaveKeepsTheLastTreeAndShowsTheError() {
    write(notes.resolve("today.txt"), "kept")
    lens(noteLens)
    runtime.start()
    awaitPanel { it.text() == "kept" }

    lens("nikol.register({")
    val broken = awaitPanel { it?.error != null }
    assertEquals("kept", broken.text())

    lens(noteLens)
    awaitPanel { it?.error == null && it.text() == "kept" }
  }

  @Test
  fun aLensThatFailsToLoadIsNotTriedAgainUntilItChanges() {
    lens("nikol.register({")
    runtime.start()
    val failed = awaitPanel { it?.error != null }
    assertTrue(failed?.isShown == false, "a lens without a tree opened the panel")
    assertTrue(synchronized(logged) { logged.single().startsWith("Note: ") }, synchronized(logged) { logged.toString() })
    changes.await { runtime.checks != 0 }
    val attempts = runtime.loadAttempts
    val checks = runtime.checks
    write(lenses.resolve("unrelated.txt"), "x")
    changes.await { runtime.checks != checks }
    assertEquals(attempts, runtime.loadAttempts)

    write(notes.resolve("today.txt"), "fixed")
    lens(noteLens)
    awaitPanel { it.text() == "fixed" }
  }

  @Test
  fun aClickRunsTheCommandTheLensAsksFor() {
    write(notes.resolve("today.txt"), "click me")
    lens(noteLens)
    runtime.start()
    awaitPanel { it.text() == "click me" }

    runtime.click("7")
    changes.await { synchronized(commands) { commands.isNotEmpty() } }
    assertEquals(listOf("tab.select" to """{"id":7}"""), synchronized(commands) { commands.toList() })
  }

  // A command asked for while the lens answers a click, a menu item or a key goes the user's way, so that only those may close or rename.
  @Test
  fun aCommandAskedForWhileTheLensAnswersTheUserIsMarkedAsTheUsers() {
    val user = mutableListOf<String>()
    val other = mutableListOf<String>()
    val running = LensRuntime(
      lenses,
      LensFiles(home),
      states,
      { name, _ -> synchronized(other) { other += name } },
      log = ::logLine,
      runUserCommand = { name, _, _ -> synchronized(user) { user += name }; changes.changed() },
    )
    try {
      lens(
        """
          nikol.register({
            start() { nikol.run("on.start"); },
            render() {
              const menu = [{ id: "close", label: "Close", onClick: (payload) => nikol.run("on.menu." + payload.id + "." + payload.item) }];
              return nikol.ui.button("b", [nikol.ui.text("ready")], { menu, onClick: () => nikol.run("on.click") });
            },
          });
        """,
      )
      running.start()
      runBlocking { withTimeout(10_000) { running.panel.first { it?.tree != null } } }
      running.click("b")
      running.menu("b", "close")
      changes.await { synchronized(user) { user.size } >= 2 }

      assertEquals(listOf("on.click", "on.menu.b.close"), synchronized(user) { user.toList() })
      assertEquals(listOf("on.start"), synchronized(other) { other.toList() })
    } finally {
      running.close()
    }
  }

  @Test
  fun aCommandRunsInTheFolderTheLensNames() {
    val project = java.nio.file.Files.createDirectories(home.resolve("src/project")).toRealPath()
    lens(
      """
        let shown = [];
        nikol.register({
          start() {
            nikol.exec("where", { dir: "$project" });
            nikol.exec("where", { dir: "$project/gone" }, { id: "gone" });
            nikol.exec("where", { dir: "src/project" }, { id: "relative" });
            nikol.exec("fixed", {}, { id: "fixed" });
          },
          event(name, payload) { if (name === "exec") shown.push(payload.id + ":" + (payload.error ?? payload.stdout.trim())); },
          render() { return nikol.ui.text(shown.sort().join(",")); },
        });
      """,
      """{ "exec": { "where": { "program": "pwd", "directory": "{dir}" }, "fixed": { "program": "pwd", "directory": "~/src/project" } } }""",
    )
    runtime.start()
    awaitPanel { (it?.tree as? LensNode.Text)?.text == "fixed:$project,gone:no-directory,relative:invalid-params,where:$project" }
  }

  // A shell runs what the folder it starts in holds, so only a lens that says so names the folder, and only on the user's click.
  @Test
  fun onlyALensThatSaysSoOpensAFolderAndOnlyOnAClick() {
    fun asked(permissions: String?): Pair<List<String>, List<String>> {
      val user = mutableListOf<String>()
      val other = mutableListOf<String>()
      val running = LensRuntime(
        lenses,
        LensFiles(home),
        states,
        { name, args -> synchronized(other) { other += "$name $args" } },
        log = ::logLine,
        runUserCommand = { name, args, _ -> synchronized(user) { user += "$name $args" }; changes.changed() },
      )
      try {
        lens(
          """
            nikol.register({
              start() { nikol.run("tab.create", { directory: "/tmp" }); nikol.run("tab.create", {}); },
              render() {
                const onClick = () => {
                  nikol.run("tab.create", { directory: "/tmp" });
                  nikol.run("workspace.create", { directory: "/tmp" });
                  nikol.run("workspace.create", {});
                };
                return nikol.ui.button("b", [nikol.ui.text("ready")], { onClick });
              },
            });
          """,
          permissions,
        )
        running.start()
        runBlocking { withTimeout(10_000) { running.panel.first { it?.tree != null } } }
        running.click("b")
        changes.await { synchronized(user) { user.any { it.startsWith("workspace.create {}") } } }
        return synchronized(user) { user.toList() } to synchronized(other) { other.toList() }
      } finally {
        running.close()
      }
    }

    val (allowed, allowedOther) = asked("""{ "directory": true }""")
    assertEquals(listOf("""tab.create {"directory":"/tmp"}""", """workspace.create {"directory":"/tmp"}""", "workspace.create {}"), allowed)
    assertEquals(listOf("tab.create {}"), allowedOther)
    val (refused, refusedOther) = asked(null)
    assertEquals(listOf("workspace.create {}"), refused)
    assertEquals(listOf("tab.create {}"), refusedOther)
    val lines = synchronized(logged) { logged.toList() }
    assertTrue(lines.any { "a folder is opened only for a lens with \"permissions.directory\": true" in it }, lines.toString())
    assertTrue(lines.any { "a folder is opened only while the lens handles a click or a key" in it }, lines.toString())
  }

  // Each resume and each project opened starts a coding agent, so a lens that loops over its rows on one click must not start one per row, nor one by each command.
  @Test
  fun aClickStartsOneAgentAndMarksOneProjectAtMost() {
    val user = mutableListOf<String>()
    val running = LensRuntime(
      lenses,
      LensFiles(home),
      states,
      { _, _ -> },
      log = ::logLine,
      runUserCommand = { name, args, lens -> synchronized(user) { user += "$lens $name $args" }; changes.changed() },
    )
    try {
      lens(
        """
          nikol.register({
            render() {
              const onClick = () => { for (const name of ["project.open", "agent.resume", "project.done.set"]) for (const n of [1, 2]) nikol.run(name, { n }); };
              return nikol.ui.button("b", [nikol.ui.text("ready")], { onClick });
            },
          });
        """,
      )
      running.start()
      runBlocking { withTimeout(10_000) { running.panel.first { it?.tree != null } } }
      running.click("b")
      running.click("b")
      changes.await { synchronized(user) { user.size } >= 4 }
      running.awaitQueued()
      val click = listOf("""Note project.open {"n":1}""", """Note project.done.set {"n":1}""")
      assertEquals(click + click, synchronized(user) { user.toList() })
    } finally {
      running.close()
    }
  }

  @Test
  fun aLensWithNothingToShowHidesThePanel() {
    lens(noteLens)
    runtime.start()
    val panel = awaitPanel { it != null }
    assertNotNull(panel)
    assertTrue(!panel.isShown)
  }

  @Test
  fun aLensImportsItsOwnFilesAndReloadsWhenOneChanges() {
    write(lenses.resolve("note/lib/text.js"), """export const text = "from lib";""")
    lens(
      """
      import { register, ui } from "nikol";
      import { text } from "./lib/text.js";
      register({ render() { return ui.button("7", [ui.text(text)]); } });
      """,
    )
    runtime.start()
    awaitPanel { it.text() == "from lib" }
    // A change made before the folder is watched would go unseen, which is the test's race and not the runtime's.
    changes.await { lenses.resolve("note/lib").toRealPath() in runtime.watchedFolders }

    write(lenses.resolve("note/lib/text.js"), """export const text = "changed";""")
    awaitPanel { it.text() == "changed" }
  }

  @Test
  fun anImportThroughALinkOutOfTheLensFolderFails() {
    write(root.resolve("outside/text.js"), """export const text = "outside";""")
    lenses.resolve("note").createDirectories()
    Files.createSymbolicLink(lenses.resolve("note/text.js"), root.resolve("outside/text.js"))
    lens(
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
  fun aLensWaitsOnAtMostSixtyFourTimersAtOnce() {
    lens(
      """
      let fired = 0;
      let done = false;
      nikol.register({
        start() { for (let i = 0; i < 100; i++) nikol.timer.after(0, "t"); },
        event(name, payload) {
          if (name !== "timer") return;
          if (payload.id === "done") done = true;
          else if (++fired === 64) nikol.timer.after(0, "done");
        },
        render() { return nikol.ui.button("7", [nikol.ui.text(fired + (done ? " done" : ""))]); },
      });
      """,
    )
    runtime.start()
    // Set once the 64th fired, "done" waits the shortest timer again, so any timer past the limit, set before it, would have fired first.
    awaitPanel { it.text()?.endsWith("done") == true }
    assertEquals("64 done", runtime.panel.value.text())
  }

  // The app's states arrive through a SharedFlow, which conflate hands over through a coroutine of its own; the first render must not show the empty state in their place.
  @Test
  fun theFirstRenderHasTheStateThatWasReady() {
    val ready = MutableSharedFlow<SharedLensState>(replay = 1).apply { check(tryEmit(SharedLensState(LensState(emptyList(), focused = false)))) }
    val rendering = LensRuntime(lenses, LensFiles(home), ready, { _, _ -> }, log = ::logLine)
    try {
      lens("""nikol.register({ render(state) { console.log("focused " + state.focused); return null; } });""")
      rendering.start()
      changes.await { synchronized(logged) { logged.isNotEmpty() } }
      assertEquals("Note: console: focused false", synchronized(logged) { logged.first() })
    } finally {
      rendering.close()
    }
  }

  @Test
  fun consoleLinesGoToTheLogWithTheLensName() {
    lens("""nikol.register({ render() { console.log("hello from the lens"); return null; } });""")
    runtime.start()
    changes.await { synchronized(logged) { logged.isNotEmpty() } }
    assertEquals("Note: console: hello from the lens", synchronized(logged) { logged.first() })
  }

  @Test
  fun aLensStartsWithAStateOfTheDocumentedShape() {
    lens("""nikol.register({ render(state) { return nikol.ui.button("7", [nikol.ui.text(Array.isArray(state.workspaces) ? "workspaces" : "none")]); } });""")
    runtime.start()
    awaitPanel { it.text() == "workspaces" }
  }

  // A lens kept in a dotfiles repository is usually linked into the lenses folder as a whole folder.
  @Test
  fun aLinkedLensFolderReloadsWhenAFileInItsTargetChanges() {
    val target = root.resolve("dotfiles/note")
    write(target.resolve("manifest.json"), """{ "name": "Note", "slot": "right" }""")
    write(target.resolve("main.js"), """nikol.register({ render() { return nikol.ui.button("7", [nikol.ui.text("first")]); } });""")
    java.nio.file.Files.createSymbolicLink(lenses.resolve("note"), target)
    runtime.start()
    awaitPanel { it.text() == "first" }
    changes.await { target.toRealPath() in runtime.watchedFolders }

    write(target.resolve("main.js"), """nikol.register({ render() { return nikol.ui.button("7", [nikol.ui.text("second")]); } });""")
    awaitPanel { it.text() == "second" }
  }

  private val bundled: Path = root.resolve("bundled").createDirectories()

  private fun footerRuntime(): LensRuntime =
    LensRuntime(lenses, LensFiles(home), states, { _, _ -> }, log = ::logLine, slot = LensSlot.FOOTER, bundledDir = bundled).also { it.afterCheck = changes::changed }

  private fun footerLens(folder: Path, text: String, enabled: Boolean = true) {
    write(folder.resolve("manifest.json"), """{ "name": "Footer", "slot": "footer", "enabled": $enabled }""")
    write(folder.resolve("main.js"), """nikol.register({ render() { return nikol.ui.text("$text"); } });""")
  }

  private fun awaitText(runtime: LensRuntime, text: String?): LensPanel? = try {
    runBlocking { withTimeout(10_000) { runtime.panel.first { (it?.tree as? LensNode.Text)?.text == text } } }
  } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
    throw AssertionError("panel stayed ${runtime.panel.value}; logged ${synchronized(logged) { logged.toList() }}", e)
  }

  @Test
  fun aBundledLensRunsWhenTheUserHasNoneForItsSlot() {
    footerLens(bundled.resolve("footer"), "bundled")
    footerRuntime().use { footer ->
      footer.start()
      assertEquals("bundled", (awaitText(footer, "bundled")?.tree as LensNode.Text).text)
    }
  }

  @Test
  fun theUsersLensForTheSlotComesBeforeTheBundledOne() {
    footerLens(bundled.resolve("footer"), "bundled")
    footerLens(lenses.resolve("mine"), "mine")
    footerRuntime().use { footer ->
      footer.start()
      awaitText(footer, "mine")
    }
  }

  @Test
  fun aDisabledFolderOfTheSameNameStopsTheBundledLens() {
    footerLens(bundled.resolve("footer"), "bundled")
    footerLens(lenses.resolve("footer"), "off", enabled = false)
    footerRuntime().use { footer ->
      footer.start()
      changes.await { footer.checks != 0 }
      assertEquals(null, footer.panel.value)
      assertEquals(0, footer.loadAttempts)
    }
  }

  @Test
  fun aMainThatLeadsOutOfTheLensFolderIsNotRead() {
    val outside = root.resolve("elsewhere.js").also { it.writeText("""nikol.register({ render() { return nikol.ui.text("outside"); } });""") }
    write(lenses.resolve("note/manifest.json"), """{ "name": "Note", "slot": "right" }""")
    Files.createSymbolicLink(lenses.resolve("note/main.js"), outside)
    runtime.start()
    val panel = awaitPanel { it?.error != null }
    assertTrue(panel?.error.orEmpty().startsWith("could not read main.js"), panel?.error)
  }

  @Test
  fun aMainThatIsAFifoIsNotOpened() {
    write(lenses.resolve("note/manifest.json"), """{ "name": "Note", "slot": "right" }""")
    assertEquals(0, ProcessBuilder("mkfifo", lenses.resolve("note/main.js").toString()).start().waitFor())
    runtime.start()
    assertTrue(awaitPanel { it?.error != null }?.error.orEmpty().startsWith("could not read main.js"))
  }
}
