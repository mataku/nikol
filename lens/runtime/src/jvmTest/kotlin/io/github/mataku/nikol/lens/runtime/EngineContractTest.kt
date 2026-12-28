package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What every lens engine must do, whether it runs lenses in the app or in a lens server. */
abstract class EngineContractTest {
  protected abstract fun newEngine(host: LensHost, limits: LensLimits): LensEngine

  protected abstract fun LensEngine.memoryBytes(): Long

  protected abstract fun LensEngine.awaitReleased(millis: Long): Boolean

  private class RecordingHost : LensHost {
    val files = mutableMapOf<String, String>()
    val watched = mutableListOf<String>()
    val timers = mutableListOf<Pair<Long, String>>()
    val commands = mutableListOf<Pair<String, String>>()
    val logged = mutableListOf<String>()

    override fun readTextFile(path: String): String? = files[path]

    override fun home(): String = "/Users/me"

    override fun listFolder(path: String): String? = if (path == "/home") """[{"name":"plan.json","modified":5}]""" else null

    override fun watchFolder(path: String) {
      watched += path
    }

    override fun timerAfter(millis: Long, id: String) {
      timers += millis to id
    }

    override fun run(name: String, argsJson: String) {
      commands += name to argsJson
    }

    override fun log(line: String) {
      logged += line
    }

    val execs = mutableListOf<String>()

    override fun exec(argsJson: String) {
      execs += argsJson
    }

    val data = mutableMapOf<String, String>()
    val stoppedExecs = mutableListOf<String>()

    override fun stopExec(id: String) {
      stoppedExecs += id
    }

    val writtenExecs = mutableListOf<Pair<String, String>>()

    override fun writeExec(id: String, text: String) {
      writtenExecs += id to text
    }

    override fun readData(path: String): String? = data[path]

    override fun writeData(path: String, text: String): Boolean {
      data[path] = text
      return true
    }
  }

  private val host = RecordingHost()
  private val engines = mutableListOf<LensEngine>()

  private fun engine(limits: LensLimits = LensLimits(loadMillis = 10_000, callMillis = 2_000)): LensEngine =
    newEngine(host, limits).also { engines += it }

  @AfterTest
  open fun closeEngines() {
    engines.forEach { it.close() }
  }

  private fun LensResult.reply(): String = assertIs<LensResult.Reply>(this, (this as? LensResult.Failed)?.message).json

  @Test
  fun aRegisteredLensRendersTheStateItIsGiven() {
    val engine = engine()
    engine.load("""nikol.register({ render(state) { return nikol.ui.text("count " + state.count); } });""").reply()

    assertEquals("""{"tree":{"type":"text","text":"count 1"}}""", engine.dispatch("""{"state":{"count":1}}""").reply())
  }

  // A lens server in a sandbox that cannot read the time zone files shows every clock in UTC, which no other test notices.
  @Test
  fun aLensKeepsTheLocalTimeZone() {
    val instant = 1_767_225_600_000L
    val engine = engine()
    engine.load("""nikol.register({ render() { return nikol.ui.text(String(new Date($instant).getTimezoneOffset())); } });""").reply()

    val offset = -java.util.TimeZone.getDefault().getOffset(instant) / 60_000
    assertEquals("""{"tree":{"type":"text","text":"$offset"}}""", engine.dispatch("""{"state":{}}""").reply())
  }

  @Test
  fun theRegistrationOutlivesLaterCalls() {
    val engine = engine()
    engine.load("""nikol.register({ render(state) { return nikol.ui.text(String(state.count)); } });""").reply()

    repeat(3) { engine.dispatch("""{"state":{"count":$it}}""").reply() }
    assertEquals("""{"tree":{"type":"text","text":"9"}}""", engine.dispatch("""{"state":{"count":9}}""").reply())
  }

  @Test
  fun anEventIsHandledBeforeTheRenderThatFollowsIt() {
    val engine = engine()
    engine.load(
      """
      var clicks = 0;
      nikol.register({
        event(name, payload) { if (name === "timer" && payload.id === "plus") clicks++; },
        render() { return nikol.ui.text("clicks " + clicks); },
      });
      """,
    ).reply()

    engine.dispatch("""{"state":{}}""").reply()
    assertEquals(
      """{"tree":{"type":"text","text":"clicks 1"}}""",
      engine.dispatch("""{"event":{"name":"timer","payload":{"id":"plus"}}}""").reply(),
    )
  }

  private val keyed = """
    let renders = 0;
    nikol.register({
      key: (state) => [state.branch, { tabs: state.tabs }],
      event() {},
      render(state) {
        renders++;
        return nikol.ui.button("b", [nikol.ui.text(renders + " renders of " + state.branch)], { onClick: () => {} });
      },
    });
  """

  @Test
  fun aNewStateDrawsAgainOnlyWhenTheLensKeyOfItChanged() {
    val engine = engine()
    engine.load(keyed).reply()

    assertTrue("1 renders of main" in engine.dispatch("""{"state":{"branch":"main","tabs":[1],"title":"a"}}""").reply())
    assertEquals("""{"same":true}""", engine.dispatch("""{"state":{"branch":"main","tabs":[1],"title":"b"}}""").reply())
    assertTrue("2 renders of main" in engine.dispatch("""{"state":{"branch":"main","tabs":[1,2],"title":"b"}}""").reply())
    assertTrue("3 renders of fix" in engine.dispatch("""{"state":{"branch":"fix","tabs":[1,2],"title":"b"}}""").reply())
    assertEquals("""{"same":true}""", engine.dispatch("""{"state":{"branch":"fix","tabs":[1,2],"title":"c"}}""").reply())
  }

  @Test
  fun anEventAndAFunctionOfAPartDrawAgainWhateverTheKey() {
    val engine = engine()
    engine.load(keyed).reply()

    engine.dispatch("""{"start":true,"state":{"branch":"main","tabs":[]}}""").reply()
    assertTrue("2 renders" in engine.sent("timer"))
    assertTrue("3 renders" in engine.sent("click", """{"id":"b"}"""))
    assertTrue("4 renders" in engine.dispatch("""{"state":{"branch":"main","tabs":[]},"event":{"name":"timer","payload":{}}}""").reply())
    assertEquals("""{"same":true}""", engine.dispatch("""{"state":{"branch":"main","tabs":[]}}""").reply())
  }

  @Test
  fun aLensWithoutAKeyDrawsAtEveryState() {
    val engine = engine()
    engine.load("""let renders = 0; nikol.register({ render() { return nikol.ui.text(String(++renders)); } });""").reply()

    engine.dispatch("""{"state":{"n":1}}""").reply()
    assertEquals("""{"tree":{"type":"text","text":"2"}}""", engine.dispatch("""{"state":{"n":1}}""").reply())
  }

  @Test
  fun aLensThatReadsNothingOfTheStateDrawsOnlyForWhatItDoesItself() {
    val engine = engine()
    engine.load("""let renders = 0; nikol.register({ key: () => null, event() {}, render() { return nikol.ui.text(String(++renders)); } });""").reply()

    engine.dispatch("""{"start":true,"state":{"n":1}}""").reply()
    repeat(3) { assertEquals("""{"same":true}""", engine.dispatch("""{"state":{"n":$it}}""").reply()) }
    assertEquals("""{"tree":{"type":"text","text":"2"}}""", engine.sent("timer"))
  }

  // An event that changed nothing gives the tree Nikol already has: it is not sent again, and the functions are those of the tree built last.
  @Test
  fun aTreeThatReadsTheSameAsTheLastIsNotSentAgainAndItsNewFunctionsRun() {
    val engine = engine()
    engine.load(
      """
      let renders = 0;
      let label = "a";
      nikol.register({
        event(name, payload) { if (payload.label) label = payload.label; },
        render() {
          const made = ++renders;
          return nikol.ui.button("b", [nikol.ui.text(label)], { onClick: () => nikol.run("render." + made) });
        },
      });
      """,
    ).reply()

    engine.dispatch("""{"state":{}}""").reply()
    assertEquals("""{"same":true}""", engine.sent("timer"))
    assertEquals("""{"same":true}""", engine.dispatch("""{"state":{"other":1}}""").reply())
    engine.sent("click", """{"id":"b"}""")
    assertEquals(listOf("render.3"), host.commands.map { it.first })
    assertTrue("\"text\":\"z\"" in engine.sent("timer", """{"label":"z"}"""))
    assertTrue("\"text\":\"a\"" in engine.sent("timer", """{"label":"a"}"""))
  }

  // Nikol refused or could not read the tree before: the lens must give its tree whole, though to the lens nothing changed.
  @Test
  fun aLensToldItsLastTreeWasNotTakenSendsItWholeAgain() {
    val engine = engine()
    engine.load(keyed).reply()

    engine.dispatch("""{"state":{"branch":"main","tabs":[]}}""").reply()
    assertEquals("""{"same":true}""", engine.dispatch("""{"state":{"branch":"main","tabs":[]}}""").reply())
    assertTrue("2 renders of main" in engine.dispatch("""{"again":true,"state":{"branch":"main","tabs":[]}}""").reply())

    val kept = engine()
    kept.load("""const tree = nikol.ui.text("kept"); nikol.register({ render() { return tree; } });""").reply()
    kept.dispatch("""{"state":{}}""").reply()
    assertEquals("""{"same":true}""", kept.dispatch("""{"state":{}}""").reply())
    assertEquals("""{"tree":{"type":"text","text":"kept"}}""", kept.dispatch("""{"again":true}""").reply())
  }

  @Test
  fun aTreeTooLargeToReadFailsEachTimeItIsAskedForAgain() {
    val engine = engine()
    engine.load("""const text = "x".repeat(1100000); nikol.register({ key: () => null, render() { return nikol.ui.text(text); } });""").reply()

    val failed = assertIs<LensResult.Failed>(engine.dispatch("""{"state":{}}"""))
    assertTrue("larger" in failed.message, failed.message)
    assertIs<LensResult.Failed>(engine.dispatch("""{"again":true,"state":{}}"""))
    assertIs<LensResult.Failed>(engine.dispatch("""{"again":true,"event":{"name":"timer","payload":{}}}"""))
  }

  @Test
  fun aKeyThatGivesNothingFailsRatherThanNeverChanging() {
    val engine = engine()
    engine.load("""nikol.register({ key: (state) => { state.branch; }, render() { return nikol.ui.text("x"); } });""").reply()

    val failed = assertIs<LensResult.Failed>(engine.dispatch("""{"state":{"branch":"main"}}"""))
    assertTrue("key gave nothing" in failed.message, failed.message)
  }

  // A tree that failed is not the one shown, so the state it failed for must not pass for drawn.
  @Test
  fun aStateWhoseTreeFailedIsDrawnAgainThoughItsKeyIsTheSame() {
    val engine = engine()
    engine.load(
      """
      let renders = 0;
      nikol.register({ key: (state) => state.n, render(state) { renders++; return nikol.ui.text(String(renders), state.n === 2 ? { width: 10n } : {}); } });
      """,
    ).reply()

    engine.dispatch("""{"state":{"n":1}}""").reply()
    assertIs<LensResult.Failed>(engine.dispatch("""{"state":{"n":2}}"""))
    assertIs<LensResult.Failed>(engine.dispatch("""{"state":{"n":2}}"""))
    assertEquals("""{"tree":{"type":"text","text":"4"}}""", engine.dispatch("""{"state":{"n":1}}""").reply())
  }

  @Test
  fun aClickRunsTheFunctionOfTheButtonWithItsIdAndIsNotCopiedToTheTree() {
    val engine = engine()
    engine.load(
      """
      let said = "";
      nikol.register({
        render() {
          return nikol.ui.column([
            nikol.ui.button("plus", [], { onClick: (payload, state) => { said = payload.id + " in " + state.name; } }),
            nikol.ui.button("minus", [], { onClick: () => { said = "minus"; } }),
            nikol.ui.text(said),
          ]);
        },
      });
      """,
    ).reply()

    assertEquals(
      """{"tree":{"type":"column","children":[{"type":"button","id":"plus","children":[]},{"type":"button","id":"minus","children":[]},{"type":"text","text":""}]}}""",
      engine.dispatch("""{"state":{"name":"nikol"}}""").reply(),
    )
    assertTrue("\"text\":\"plus in nikol\"" in engine.sent("click", """{"id":"plus"}"""))
  }

  @Test
  fun whatTheUserDoesToAPartNeverReachesTheLensEvent() {
    val engine = engine()
    engine.load(
      """
      const seen = [];
      nikol.register({
        event(name) { seen.push(name); },
        render() { return nikol.ui.column([nikol.ui.button("a", [], { onClick: () => seen.push("onClick") }), nikol.ui.text(seen.join(" "))]); },
      });
      """,
    ).reply()

    engine.dispatch("""{"state":{}}""").reply()
    for (name in listOf("click", "menu", "select", "change", "submit", "cancel", "reorder")) engine.sent(name, """{"id":"none"}""")
    assertEquals(emptyList(), host.logged)
    engine.sent("click", """{"id":"a"}""")
    assertTrue("\"text\":\"onClick key\"" in engine.sent("key", """{"key":"a"}"""))
  }

  @Test
  fun eachEventOfAPartRunsItsOwnFunctionAlsoWhenTwoPartsShareAnId() {
    val engine = engine()
    engine.load(
      """
      const seen = [];
      const say = (what) => (payload) => seen.push(what + ":" + JSON.stringify(payload));
      const { ui } = nikol;
      nikol.register({
        render() {
          return ui.panel({
            header: [ui.closeButton("x", { onClick: say("close") })],
            body: ui.column([
              ui.column([ui.button("w", [], { onClick: say("click") })], { id: "w", reorder: "rows", onReorder: say("reorder") }),
              ui.tabs("t", "a", [{ id: "a", label: "A" }], { onSelect: say("tabs") }),
              ui.select("s", "a", [{ id: "a", label: "A" }], { onSelect: say("select") }),
              ui.slider("v", 1, { onChange: say("slider") }),
              ui.switch("sw", true, { onClick: say("switch") }),
              ui.checkbox("c", true, "C", { onClick: say("checkbox") }),
              ui.disclosure("d", true, [], { onClick: say("disclosure") }),
              ui.textField("f", "", { onChange: say("typed"), onSubmit: say("submit"), onCancel: say("cancel") }),
              ui.text(seen.join(" ")),
            ]),
          });
        },
      });
      """,
    ).reply()

    engine.dispatch("""{"state":{}}""").reply()
    val sent = listOf(
      "click" to "x", "click" to "w", "reorder" to "w", "select" to "t", "select" to "s", "change" to "v", "click" to "sw", "click" to "c", "click" to "d",
      "change" to "f", "submit" to "f", "cancel" to "f",
    )
    val reply = sent.map { (name, id) -> engine.sent(name, """{"id":"$id"}""") }.last()

    val expected = listOf("close" to "x", "click" to "w", "reorder" to "w", "tabs" to "t", "select" to "s", "slider" to "v", "switch" to "sw", "checkbox" to "c", "disclosure" to "d", "typed" to "f", "submit" to "f", "cancel" to "f")
      .joinToString(" ") { (what, id) -> """$what:{\"id\":\"$id\"}""" }
    assertTrue(expected in reply, reply)
  }

  @Test
  fun aMenuItemRunsItsOwnFunction() {
    val engine = engine()
    engine.load(
      """
      const seen = [];
      const item = (id) => ({ id, label: id, onClick: (payload) => seen.push(payload.id + ">" + payload.item) });
      nikol.register({
        render() {
          return nikol.ui.column([
            nikol.ui.button("row", [], { menu: [item("close"), item("rename")], onClick: () => seen.push("click") }),
            nikol.ui.menuButton("more", [], { items: [item("close")] }),
            nikol.ui.text(seen.join(" ")),
          ]);
        },
      });
      """,
    ).reply()

    assertFalse("onClick" in engine.dispatch("""{"state":{}}""").reply())
    engine.sent("menu", """{"id":"row","item":"rename"}""")
    assertTrue("\"text\":\"row>rename more>close\"" in engine.sent("menu", """{"id":"more","item":"close"}"""))
    assertEquals("""{"same":true}""", engine.sent("menu", """{"id":"more","item":"rename"}"""))
  }

  @Test
  fun aTreeReturnedAgainKeepsItsFunctionsAndANewOneReplacesThem() {
    val engine = engine()
    engine.load(
      """
      let clicks = 0;
      let tree = null;
      nikol.register({
        event(name) { if (name === "timer") tree = nikol.ui.button("b", [nikol.ui.text("new")], { onClick: () => { clicks += 10; } }); },
        render() {
          if (tree === null) tree = nikol.ui.button("a", [], { onClick: () => { clicks++; nikol.run("clicked", { clicks }); } });
          return tree;
        },
      });
      """,
    ).reply()

    engine.dispatch("""{"state":{}}""").reply()
    assertEquals("""{"same":true}""", engine.sent("click", """{"id":"a"}"""))
    assertEquals("""{"same":true}""", engine.sent("click", """{"id":"a"}"""))
    engine.sent("timer")
    engine.sent("click", """{"id":"a"}""")

    assertEquals(listOf("clicked" to """{"clicks":1}""", "clicked" to """{"clicks":2}"""), host.commands)
  }

  @Test
  fun anEventThatReachesNoFunctionIsLoggedOnceForItsPart() {
    val engine = engine()
    engine.load("""nikol.register({ render() { return nikol.ui.button("a", [], { menu: [{ id: "close", label: "Close" }] }); } });""").reply()

    engine.dispatch("""{"state":{}}""").reply()
    repeat(2) { engine.sent("click", """{"id":"a"}""") }
    engine.sent("menu", """{"id":"a","item":"close"}""")

    assertEquals(
      listOf(
        """the click on "a" reached no onClick: a part takes it with a function of its own, and the lens's event does not get it""",
        """the menu item "close" of "a" reached no onClick of the item: a part takes it with a function of its own, and the lens's event does not get it""",
      ),
      host.logged,
    )
  }

  @Test
  fun aLensWithoutFunctionsDoesNotFillItsLog() {
    val engine = engine()
    engine.load("""nikol.register({ render() { return nikol.ui.column(Array.from({ length: 50 }, (_, row) => nikol.ui.button("row:" + row, []))); } });""").reply()

    engine.dispatch("""{"state":{}}""").reply()
    repeat(50) { engine.sent("click", """{"id":"row:$it"}""") }

    assertEquals(20, host.logged.size)
  }

  // A click sent just before the tree changed, or the text of a field that has gone, is no mistake of the lens's.
  @Test
  fun anEventForAPartTheTreeNoLongerHoldsIsNotLogged() {
    val engine = engine()
    engine.load("""nikol.register({ render() { return nikol.ui.button("a", [], { menu: [{ id: "close", label: "Close" }], onClick: () => {} }); } });""").reply()

    engine.dispatch("""{"state":{}}""").reply()
    engine.sent("click", """{"id":"gone"}""")
    engine.sent("submit", """{"id":"rename:1","text":"dev"}""")
    engine.sent("menu", """{"id":"gone","item":"close"}""")
    engine.sent("menu", """{"id":"a","item":"gone"}""")

    assertEquals(emptyList(), host.logged)
  }

  // A sidebar renders at every change of the state, several times a second, so the tree is read for its functions only when the user does something to a part.
  @Test
  fun theTreeIsReadForItsFunctionsOnlyWhenThePartsAreUsed() {
    val engine = engine()
    engine.load(
      """
      let reads = 0;
      let clicks = 0;
      nikol.register({
        render() {
          const button = { type: "button", id: "a", children: [nikol.ui.text(reads + " reads, " + clicks + " clicks")] };
          Object.defineProperty(button, "onClick", { get() { reads++; return () => { clicks++; }; } });
          return button;
        },
      });
      """,
    ).reply()

    assertTrue("0 reads, 0 clicks" in engine.dispatch("""{"state":{}}""").reply())
    repeat(5) { assertEquals("""{"same":true}""", engine.dispatch("""{"state":{"n":$it}}""").reply()) }
    assertTrue("1 reads, 1 clicks" in engine.sent("click", """{"id":"a"}"""))
  }

  // Nikol cuts some ids at a hundred characters, so a longer id is also found by its first hundred; that must not take the click of a part whose id is those hundred.
  @Test
  fun aLongIdDoesNotTakeTheClickOfThePartWhoseIdIsItsFirstHundredCharacters() {
    val short = "a".repeat(100)
    for (order in listOf("[short, long]", "[long, short]")) {
      val engine = engine()
      engine.load(
        """
        const short = "$short";
        const long = short + "x";
        nikol.register({ render() { return nikol.ui.column($order.map((id) => nikol.ui.closeButton(id, { onClick: () => nikol.run(id === short ? "short" : "long") }))); } });
        """,
      ).reply()
      engine.dispatch("""{"state":{}}""").reply()
      host.commands.clear()
      engine.sent("click", """{"id":"$short"}""")
      assertEquals(listOf("short"), host.commands.map { it.first }, order)
    }
  }

  @Test
  fun twoLongIdsWithTheSameFirstHundredCharactersAreNotFoundByThem() {
    val start = "a".repeat(100)
    val engine = engine()
    engine.load("""nikol.register({ render() { return nikol.ui.column(["x", "y"].map((end) => nikol.ui.closeButton("$start" + end, { onClick: () => nikol.run(end) }))); } });""").reply()

    engine.dispatch("""{"state":{}}""").reply()
    engine.sent("click", """{"id":"$start"}""")
    engine.sent("click", """{"id":"${start}y"}""")

    assertEquals(listOf("y"), host.commands.map { it.first })
  }

  // Nikol leaves out a menu item whose id is not a text, so its function must not answer for the item shown under the same text.
  @Test
  fun aMenuItemWhoseIdIsNotATextHasNoFunction() {
    val engine = engine()
    engine.load(
      """
      const menu = [{ id: "5", label: "Shown", onClick: () => nikol.run("shown") }, { id: 5, label: "Dropped", onClick: () => nikol.run("dropped") }];
      nikol.register({ render() { return nikol.ui.button("b", [], { menu }); } });
      """,
    ).reply()

    engine.dispatch("""{"state":{}}""").reply()
    engine.sent("menu", """{"id":"b","item":"5"}""")

    assertEquals(listOf("shown"), host.commands.map { it.first })
  }

  @Test
  fun aTreeThatCannotBeSentLeavesTheFunctionsOfTheTreeShown() {
    val engine = engine()
    engine.load(
      """
      let broken = false;
      nikol.register({
        event(name) { if (name === "timer") broken = !broken; },
        render() {
          if (broken) return nikol.ui.column([nikol.ui.button("a", [], { onClick: () => nikol.run("new") }), nikol.ui.text("x", { width: 10n })]);
          return nikol.ui.button("a", [], { onClick: () => nikol.run("shown") });
        },
      });
      """,
    ).reply()

    engine.dispatch("""{"state":{}}""").reply()
    assertIs<LensResult.Failed>(engine.dispatch("""{"event":{"name":"timer","payload":{}}}"""))
    assertIs<LensResult.Failed>(engine.dispatch("""{"state":{}}"""), "the same broken tree fails again rather than passing for the one shown")
    host.commands.clear()
    assertIs<LensResult.Failed>(engine.dispatch("""{"event":{"name":"click","payload":{"id":"a"}}}"""))

    assertEquals(listOf("shown"), host.commands.map { it.first })
  }

  @Test
  fun aTreeThatHoldsItselfFailsAtOnce() {
    val engine = engine()
    engine.load(
      """
      nikol.register({
        render() {
          const column = nikol.ui.column([]);
          column.children.push(column, column);
          return column;
        },
      });
      """,
    ).reply()

    val started = System.nanoTime()
    val failed = assertIs<LensResult.Failed>(engine.dispatch("""{"state":{}}"""))

    assertFalse(failed.stopped, failed.message)
    assertTrue((System.nanoTime() - started) / 1_000_000 < 1_000, failed.message)
  }

  @Test
  fun aPartNamedAfterSomethingEveryObjectHasIsLeftToNikol() {
    val engine = engine()
    engine.load("""nikol.register({ render() { return nikol.ui.column([{ type: "constructor", id: "x" }, { type: "__proto__", id: "y" }, { type: "toString", id: "z", children: [] }]); } });""").reply()

    assertTrue("\"type\":\"constructor\"" in engine.dispatch("""{"state":{}}""").reply())
  }

  // A call past the limit stops the lens and the reply is then a failure, so this holds the slowest input the list's own limits allow inside one call:
  // ten thousand items of the longest text it reads, and eight words whose letters are found only at each text's end.
  @Test
  fun aChooserRanksTenThousandLongItemsAgainstEightWordsInsideOneCall() {
    val engine = engine()
    engine.load(
      """
      const list = nikol.chooser({ limit: 2 });
      list.items = Array.from({ length: 10000 }, (_, at) => ({ id: at, title: "a".repeat(380) + "/File" + at + ".kz" }));
      nikol.register({
        render() { return nikol.ui.column([nikol.ui.text(list.selected.id + " of " + list.view().children.length), list.view()]); },
      });
      """,
    ).reply()

    engine.dispatch("""{"state":{}}""").reply()
    // Every item matches these words in the order given, so the rows are the ones shown before and the lens answers that nothing changed: what counts here is that it answers.
    assertEquals("""{"same":true}""", engine.dispatch("""{"event":{"name":"change","payload":{"id":"chooser:query","text":"kz kz kz kz kz kz kz kz"}}}""").reply())
    assertTrue("\"text\":\"4242 of 3\"" in engine.dispatch("""{"event":{"name":"change","payload":{"id":"chooser:query","text":"e4242 kz"}}}""").reply())
  }

  @Test
  fun theLastStateIsKeptForAnEventWithoutOne() {
    val engine = engine()
    engine.load("""nikol.register({ render(state) { return nikol.ui.text(state.name); } });""").reply()

    engine.dispatch("""{"state":{"name":"kept"}}""").reply()
    // Drawn from the state kept, the tree reads as the one before, which is what the lens answers then.
    assertEquals("""{"same":true}""", engine.dispatch("""{"event":{"name":"timer","payload":{}}}""").reply())
  }

  @Test
  fun aLensThatRendersNothingReturnsANullTree() {
    val engine = engine()
    engine.load("""nikol.register({ render() { return null; } });""").reply()

    assertEquals("""{"tree":null}""", engine.dispatch("""{"state":{}}""").reply())
  }

  @Test
  fun aLensThatReturnsItsLastTreeAgainIsAnsweredWithoutTheTree() {
    val engine = engine()
    engine.load("""var tree = nikol.ui.text("kept"); nikol.register({ render() { return tree; } });""").reply()

    assertEquals("""{"tree":{"type":"text","text":"kept"}}""", engine.dispatch("""{"state":{}}""").reply())
    assertEquals("""{"same":true}""", engine.dispatch("""{"state":{"other":1}}""").reply())
  }

  @Test
  fun aThrowingRenderIsReportedWithoutStoppingTheEngine() {
    val engine = engine()
    engine.load("""var fail = true; nikol.register({ render() { if (fail) { fail = false; throw new Error("broken"); } return null; } });""").reply()

    val failed = assertIs<LensResult.Failed>(engine.dispatch("""{"state":{}}"""))
    assertTrue("broken" in failed.message, failed.message)
    assertEquals(false, failed.stopped)
    assertEquals("""{"tree":null}""", engine.dispatch("""{"state":{}}""").reply())
  }

  @Test
  fun aSyntaxErrorFailsTheLoad() {
    val failed = assertIs<LensResult.Failed>(engine().load("nikol.register({"))
    assertTrue(failed.stopped)
  }

  @Test
  fun aLensMayExportFunctionsForItsTests() {
    val engine = engine()
    engine.load("""export function label(n) { return "n=" + n; } nikol.register({ render(s) { return nikol.ui.text(label(s.n)); } });""").reply()

    assertEquals("""{"tree":{"type":"text","text":"n=2"}}""", engine.dispatch("""{"state":{"n":2}}""").reply())
  }

  @Test
  fun theHomeFolderIsAValueOfTheApiAndTheModule() {
    val engine = engine()
    engine.load(
      """
      import { home } from "nikol";
      nikol.register({ render() { return nikol.ui.text(home + " " + nikol.home); } });
      """,
    ).reply()

    assertEquals("""{"tree":{"type":"text","text":"/Users/me /Users/me"}}""", engine.dispatch("""{"state":{}}""").reply())
  }

  @Test
  fun hostFunctionsReachTheHost() {
    host.files["/home/plan.json"] = """{"title":"Ship"}"""
    val engine = engine()
    engine.load(
      """
      nikol.register({
        start() { nikol.watchFolder("/home"); nikol.timer.after(250, "tick"); nikol.run("tab.select", { id: 3 }); },
        render() {
          const text = nikol.readTextFile("/home/plan.json");
          const missing = nikol.readTextFile("/home/none.json");
          return nikol.ui.text(JSON.parse(text).title + " " + missing + " " + nikol.listFolder("/home")[0].name + " " + nikol.listFolder("/none"));
        },
      });
      """,
    ).reply()

    assertEquals("""{"tree":{"type":"text","text":"Ship null plan.json null"}}""", engine.dispatch("""{"start":true,"state":{}}""").reply())
    assertEquals(listOf("/home"), host.watched)
    assertEquals(listOf(250L to "tick"), host.timers)
    assertEquals(listOf("tab.select" to """{"id":3}"""), host.commands)
  }

  @Test
  fun aRunawayRenderIsStoppedAndTheEngineIsNotUsedAgain() {
    val engine = engine(LensLimits(loadMillis = 10_000, callMillis = 300))
    engine.load("""nikol.register({ render(s) { if (s.spin) { while (true) {} } return null; } });""").reply()
    engine.dispatch("""{"state":{"spin":false}}""").reply()

    val started = System.nanoTime()
    val failed = assertIs<LensResult.Failed>(engine.dispatch("""{"state":{"spin":true}}"""))
    val waited = (System.nanoTime() - started) / 1_000_000

    assertTrue(failed.stopped)
    assertTrue(waited < 2_000, "waited $waited ms")
    assertIs<LensResult.Failed>(engine.dispatch("""{"state":{"spin":false}}"""))
  }

  private fun LensEngine.sent(name: String, payload: String = "{}"): String = dispatch("""{"event":{"name":"$name","payload":$payload}}""").reply()

  private fun told(): List<String> = host.commands.filter { it.first.startsWith("action.") }.map { "${it.first} ${it.second}" }

  @Test
  fun anActionAsksForATextAndGoesOnWithWhatWasTyped() {
    val engine = engine()
    engine.load(
      """
        nikol.action({
          async run() {
            const name = await nikol.input({ placeholder: "Branch name…", value: "feature/" });
            nikol.run("tab.select", { id: name });
          },
        });
      """,
    ).reply()

    val asked = engine.dispatch("""{"start":true,"state":{}}""").reply()
    assertEquals("""{"tree":{"type":"column","children":[{"placeholder":"Branch name…","type":"textField","id":"action:input:1","value":"feature/"}],"padding":8}}""", asked)
    assertEquals(listOf("""action.started {"timeout":10}"""), told())

    engine.sent("change", """{"id":"action:input:1","text":"feature/x"}""")
    assertEquals("""{"tree":null}""", engine.sent("key", """{"key":"enter"}"""))
    assertEquals(listOf("tab.select" to """{"id":"feature/x"}""", "action.done" to "{}"), host.commands.drop(1))
  }

  @Test
  fun aQuestionThatIsCancelledAnswersNullAndTheActionGoesOn() {
    val engine = engine()
    engine.load(
      """
        nikol.action({
          timeout: 4000,
          async run() {
            const name = await nikol.input();
            nikol.run("clipboard.write", { text: String(name) });
            const again = await nikol.input();
            nikol.run("clipboard.write", { text: String(again) });
          },
        });
      """,
    ).reply()
    engine.dispatch("""{"start":true,"state":{}}""").reply()
    assertEquals(listOf("""action.started {"timeout":300}"""), told())

    engine.sent("action.cancel")
    val second = engine.dispatch("""{"state":{}}""").reply()
    assertTrue("action:input:2" in second, second)
    engine.sent("key", """{"key":"enter"}""")
    assertEquals(listOf("""{"text":"null"}""", """{"text":""}"""), host.commands.filter { it.first == "clipboard.write" }.map { it.second })
    assertEquals("action.done {}", told().last())
  }

  @Test
  fun anActionChoosesOneItemOrSeveral() {
    val engine = engine()
    engine.load(
      """
        nikol.action({
          async run() {
            const one = await nikol.choose(["apple", "banana", "cherry"], { placeholder: "Fruit…" });
            const several = await nikol.choose(["apple", "banana", "cherry"], { multiple: true });
            nikol.run("clipboard.write", { text: JSON.stringify([one, several]) });
          },
        });
      """,
    ).reply()
    val asked = engine.dispatch("""{"start":true,"state":{}}""").reply()
    assertTrue(""""id":"action:choose:1:query"""" in asked && "Fruit…" in asked, asked)
    engine.sent("key", """{"key":"down"}""")
    engine.sent("key", """{"key":"enter"}""")
    engine.sent("key", """{"key":"tab","shift":false}""")
    engine.sent("key", """{"key":"down"}""")
    engine.sent("key", """{"key":"tab","shift":false}""")
    engine.sent("key", """{"key":"enter"}""")
    assertEquals(listOf("""{"text":"[\"banana\",[\"apple\",\"cherry\"]]"}"""), host.commands.filter { it.first == "clipboard.write" }.map { it.second })
  }

  @Test
  fun anActionWaitsForAProgramAndReadsWhatItPrinted() {
    val engine = engine()
    engine.load(
      """
        nikol.action({
          async run() {
            const status = await nikol.exec(["git", "status", "--short"], { directory: nikol.tab.directory });
            nikol.run("clipboard.write", { text: status.code + ":" + status.stdout });
            try {
              await nikol.exec(["nothing-here"]);
            } catch (error) {
              nikol.run("clipboard.write", { text: error.message });
            }
          },
        });
      """,
    ).reply()
    engine.dispatch("""{"start":true,"state":{"workspaces":[{"active":true,"tabs":[{"active":false,"directory":"/a"},{"active":true,"directory":"/Users/me/src"}]}]}}""").reply()
    assertEquals(listOf("""{"id":"action:exec:1","argv":["git","status","--short"],"directory":"/Users/me/src"}"""), host.execs)

    engine.sent("exec", """{"id":"action:exec:1","code":1,"stdout":" M a.txt\n","stderr":"","truncated":false,"error":null}""")
    assertEquals("""{"id":"action:exec:2","argv":["nothing-here"],"directory":null}""", host.execs.last())
    engine.sent("exec", """{"id":"action:exec:2","code":null,"stdout":"","stderr":"","truncated":false,"error":"not-found"}""")
    assertEquals(listOf("""{"text":"1: M a.txt\n"}""", """{"text":"nothing-here: not-found"}"""), host.commands.filter { it.first == "clipboard.write" }.map { it.second })
    assertEquals("action.done {}", told().last())
  }

  // The try around a lens's call does not see what an async function throws after it waited, so the action reports it itself.
  @Test
  fun anActionThatThrowsBeforeOrAfterWaitingSaysWhy() {
    for ((body, message) in listOf(
      """throw new Error("at once");""" to "at once",
      """await nikol.input(); throw new Error("after the answer");""" to "after the answer",
      """await nikol.input(); throw "a text";""" to "a text",
    )) {
      host.commands.clear()
      val engine = engine()
      engine.load("""nikol.action({ async run() { $body } });""").reply()
      engine.dispatch("""{"start":true,"state":{}}""").reply()
      engine.sent("key", """{"key":"enter"}""")
      assertEquals("""action.failed {"message":"$message"}""", told().last())
    }
  }

  // What the runner of actions sends after each event, to read the question asked since.
  @Test
  fun aCallWithoutAStateOrAnEventDrawsWithTheStateBefore() {
    val engine = engine()
    engine.load("""let calls = 0; nikol.register({ render(state) { return nikol.ui.text(state.name + " " + ++calls); } });""").reply()

    assertEquals("""{"tree":{"type":"text","text":"first 1"}}""", engine.dispatch("""{"state":{"name":"first"}}""").reply())
    assertEquals("""{"tree":{"type":"text","text":"first 2"}}""", engine.dispatch("{}").reply())
  }

  // Whether a lens out of memory still has room for the error that says so depends on what else it holds, so null must read as that too.
  @Test
  fun aThrownNullIsReportedAsWhatQuickJsThrowsWhenOutOfMemory() {
    val engine = engine()
    engine.load("""nikol.register({ render() { throw null; } });""").reply()

    val failed = assertIs<LensResult.Failed>(engine.dispatch("""{"state":{}}"""))
    assertEquals("the lens threw null, as QuickJS does for a lens that is out of memory", failed.message)
  }

  @Test
  fun aLensThatAllocatesWithoutEndStopsAtTheMemoryLimit() {
    val engine = engine(LensLimits(loadMillis = 10_000, callMillis = 20_000, memoryBytes = 8L * 1024 * 1024))
    engine.load("""nikol.register({ render() { const all = []; while (true) { all.push(new Array(100000).fill(7)); } } });""").reply()

    val failed = assertIs<LensResult.Failed>(engine.dispatch("""{"state":{}}"""))
    assertTrue("memory" in failed.message.lowercase(), failed.message)
    assertTrue(engine.memoryBytes() <= 8L * 1024 * 1024, "${engine.memoryBytes()} bytes")
  }


  @Test
  fun consoleLinesReachTheHostUpToALimitPerCall() {
    val engine = engine()
    engine.load("""nikol.register({ render() { console.log("rendering", 1, { a: 1 }); for (let i = 0; i < 150; i++) console.warn("line " + i + "x".repeat(1100)); return null; } });""").reply()

    engine.dispatch("""{"state":{}}""").reply()
    assertEquals("rendering 1 [object Object]", host.logged.first())
    assertEquals(101, host.logged.size)
    assertEquals("(more lines of this call left out)", host.logged.last())
    assertTrue(host.logged.all { it.length <= 1_000 })

    engine.dispatch("""{"state":{}}""").reply()
    assertEquals(202, host.logged.size)
  }

  @Test
  fun manyCallsDoNotGrowTheLensMemory() {
    val engine = engine()
    engine.load("""nikol.register({ render(s) { return nikol.ui.column(Array.from({ length: 50 }, (_, i) => nikol.ui.text(s.word + i))); } });""").reply()
    repeat(200) { engine.dispatch("""{"state":{"word":"w$it"}}""").reply() }
    val settled = engine.memoryBytes()

    // 2,500 calls find a leak of 27 bytes a call, less than one small string of those each call makes; each call of the server's engine is a round trip.
    repeat(2_500) { engine.dispatch("""{"state":{"word":"w$it"}}""").reply() }
    assertTrue(engine.memoryBytes() - settled < 64 * 1024, "${engine.memoryBytes() - settled} bytes over 2,500 calls")
  }

  // The space beside a panel's body must reach the tree, not only the reader of a tree written by hand.
  @Test
  fun aPanelCarriesTheSpaceBesideItsBody() {
    val engine = engine()
    engine.load("""nikol.register({ render() { return nikol.ui.panel({ header: [], body: nikol.ui.text("x"), paddingX: 8 }); } });""").reply()
    assertEquals(
      """{"tree":{"type":"panel","header":[],"body":{"type":"text","text":"x"},"paddingX":8}}""",
      engine.dispatch("""{"start":true,"state":{}}""").reply(),
    )
  }

  @Test
  fun aPanelCarriesWhetherItShowsItsTitle() {
    val engine = engine()
    engine.load("""nikol.register({ render() { return nikol.ui.panel({ header: [], body: null, showTitle: false }); } });""").reply()
    assertEquals("""{"tree":{"type":"panel","header":[],"body":null,"showTitle":false}}""", engine.dispatch("""{"start":true,"state":{}}""").reply())
  }

  @Test
  fun aLensShowsANoticeByImportOrThroughNikol() {
    val engine = engine()
    engine.load(
      """
        import { register, ui, notice } from "nikol";
        register({
          start() { notice.show("Copied"); nikol.notice.show(42); },
          render() { return ui.text("x"); },
        });
      """,
    ).reply()
    engine.dispatch("""{"start":true,"state":{}}""").reply()
    assertEquals(listOf("lens.notice.show" to """{"text":"Copied"}""", "lens.notice.show" to """{"text":"42"}"""), host.commands)
  }

  @Test
  fun aLensWritesAndReadsItsDataAndCopiesText() {
    val engine = engine()
    engine.load(
      """
        import { register, ui, data, clipboard } from "nikol";
        register({
          start() { data.write("done.json", JSON.stringify({ a: 1 })); clipboard.write("https://example.com"); },
          render() { return ui.text(String(data.write("x", "y")) + ":" + data.read("done.json") + ":" + data.read("none")); },
        });
      """,
    ).reply()
    assertEquals("""{"tree":{"type":"text","text":"true:{\"a\":1}:null"}}""", engine.dispatch("""{"start":true,"state":{}}""").reply())
    assertEquals(listOf("clipboard.write" to """{"text":"https://example.com"}"""), host.commands)
  }

  @Test
  fun aLensStopsAProgramItStarted() {
    engine().load("""import { register, exec } from "nikol"; exec.write("viewer", "h"); exec.stop("viewer"); register({});""").reply()
    assertEquals(listOf("viewer" to "h"), host.writtenExecs)
    assertEquals(listOf("viewer"), host.stoppedExecs)
  }

  @Test
  fun aLensImportsTheButtonBadge() {
    engine().load("""import { register, button } from "nikol"; button.badge(true); register({});""").reply()
    assertEquals(listOf("lens.button.badge" to """{"on":true}"""), host.commands)
  }

  @Test
  fun aLensSetsItsDockBadge() {
    engine().load("""import { register, dock } from "nikol"; dock.badge(3); dock.badge(2.5); dock.badge("4"); dock.badge(-1); dock.badge(1e30); dock.badge(); register({});""").reply()
    assertEquals(
      listOf(3, 0, 0, 0, 99999, 0).map { "lens.dock.badge" to """{"count":$it}""" },
      host.commands,
    )
  }

  @Test
  fun aLensImportsNikolAndItsOwnFiles() {
    val files = mapOf("lib/label.js" to """export const label = (n) => "n=" + n;""")
    val engine = engine()
    engine.load(
        """
        import { register, ui } from "nikol";
        import { label } from "./lib/label.js";
        register({ render(s) { return ui.text(label(s.n)); } });
        """,
        files::get,
      ).reply()

    assertEquals("""{"tree":{"type":"text","text":"n=3"}}""", engine.dispatch("""{"state":{"n":3}}""").reply())
  }

  @Test
  fun anImportOutsideTheLensFolderIsRefused() {
    val failed = assertIs<LensResult.Failed>(engine().load("""import { x } from "../other/secret.js";""") { "export const x = 1;" })
    assertTrue("../other/secret.js" in failed.message, failed.message)
  }

  @Test
  fun anImportOfDataInsteadOfJavaScriptIsRefused() {
    for (type in listOf("json", "text", "bytes")) {
      val source = """import data from "./data.txt" with { type: "$type" }; import { register } from "nikol"; register({});"""
      val failed = assertIs<LensResult.Failed>(engine().load(source) { "{}" }, type)
      assertTrue("data.txt" in failed.message, failed.message)
    }
  }


  @Test
  fun aLensThatFailsToLoadHasItsRuntimeClosed() {
    val engine = engine()
    assertIs<LensResult.Failed>(engine.load("this is not javascript ("))
    assertTrue(engine.awaitReleased(5_000))
  }

  @Test
  fun aLensStoppedForRunningTooLongHasItsRuntimeClosed() {
    val engine = engine(LensLimits(loadMillis = 10_000, callMillis = 300))
    engine.load("""nikol.register({ render() { while (true) {} } });""").reply()
    assertIs<LensResult.Failed>(engine.dispatch("""{"state":{}}"""))
    assertTrue(engine.awaitReleased(5_000))
  }

  @Test
  fun aLensThatKeepsRunningKeepsItsRuntime() {
    val engine = engine()
    engine.load("""nikol.register({ render() { return nikol.ui.text("x"); } });""").reply()
    engine.dispatch("""{"state":{}}""").reply()
    assertFalse(engine.awaitReleased(50))
  }
}
