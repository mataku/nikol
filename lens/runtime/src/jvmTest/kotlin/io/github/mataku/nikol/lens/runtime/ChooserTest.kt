package io.github.mataku.nikol.lens.runtime

import io.github.mataku.nikol.lens.core.LensLimits
import io.github.mataku.nikol.lens.core.LensSlot
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChooserTest {
  private val host = object : LensHost {
    override fun readTextFile(path: String): String? = null

    override fun listFolder(path: String): String? = null

    override fun watchFolder(path: String) {}

    override fun timerAfter(millis: Long, id: String) {}

    override fun run(name: String, argsJson: String) {
      commands += name to argsJson
    }
  }
  private val commands = mutableListOf<Pair<String, String>>()
  private val engine = QuickJsEngine(host, LensLimits())

  @AfterTest
  fun close() = engine.close()

  /** What a lens made of one list shows: the list's rows and, under them, what its `event` last returned. */
  private class Shown(val tree: LensNode.Column) {
    val list = tree.children[0] as LensNode.Column
    val field = list.children[0] as LensNode.TextField
    val scroll = list.children.filterIsInstance<LensNode.Scroll>().singleOrNull()
    val buttons = scroll?.children.orEmpty().map { it as LensNode.Button }
    val titles = buttons.map { texts(it).first() }
    val selected = buttons.singleOrNull { it.selected }?.let { texts(it).first() }
    val notes = list.children.drop(2).filterIsInstance<LensNode.Text>().map { it.text }
    val picked = (tree.children[1] as LensNode.Text).text
  }

  private var last: Shown? = null

  // A lens answers that its tree reads the same as the one before rather than sending it again.
  private fun shown(result: LensResult): Shown {
    val reply = assertIs<LensResult.Reply>(result, "$result").json
    val tree = lensTree(reply, LensSlot.POPUP)
    if (tree is LensTree.Unchanged) return last ?: error("the lens says its first tree is the same as one before")
    return Shown(assertIs<LensTree.Shown>(tree, reply).node as LensNode.Column).also { last = it }
  }

  private fun list(options: String, items: List<String>? = null): Shown {
    val given = items?.joinToString(",", "[", "]") { JsonPrimitive(it).toString() }
    val source = """
      let picked = "";
      const list = nikol.chooser(Object.assign({ onChoose: (item) => { picked = JSON.stringify(item); } }, $options));
      ${if (given == null) "" else "list.items = $given;"}
      nikol.register({
        event(name, payload) {
          if (name === "items") list.items = payload.items;
          list.event(name, payload);
          if (name === "read") picked = JSON.stringify({ query: list.query, selected: list.selected });
          if (name === "checked") picked = JSON.stringify(list.checked);
        },
        render() { return nikol.ui.column([list.view(), nikol.ui.text(picked)]); },
      });
    """
    assertIs<LensResult.Reply>(engine.load(source))
    return shown(engine.dispatch("""{"state":{}}"""))
  }

  private fun event(name: String, payload: String): Shown = shown(engine.dispatch("""{"event":{"name":"$name","payload":$payload}}"""))

  private fun type(text: String): Shown = event("change", buildJsonObject { put("id", "chooser:query"); put("text", text) }.toString())

  private fun key(key: String): Shown = event("key", """{"key":"$key"}""")

  private fun tab(shift: Boolean = false): Shown = event("key", """{"key":"tab","shift":$shift}""")

  /** The titles of the rows drawn with a check, in a list that takes several. */
  private val Shown.checks get() = buttons.map(::texts).filter { it.first() == "✓" }.map { it[1] }

  /** The title of the selected row in a list that takes several, whose rows start with the check. */
  private val Shown.at get() = buttons.singleOrNull { it.selected }?.let { texts(it)[1] }

  private val fruits = listOf("apple", "banana", "cherry")

  @Test
  fun showsEveryItemInItsOrderUnderAFieldWithTheFirstSelected() {
    val shown = list("""{ placeholder: "Fruit…" }""", fruits)
    assertEquals(LensNode.TextField("chooser:query", "", "Fruit…"), shown.field)
    assertEquals(fruits, shown.titles)
    assertEquals("apple", shown.selected)
    assertEquals(shown.buttons.first().id, shown.scroll?.reveal)
  }

  @Test
  fun typingKeepsTheItemsThatHoldTheLettersInOrder() {
    list("{}", listOf("src/app/Main.kt", "docs/readme.md", "src/lens/Tree.kt"))
    assertEquals(listOf("src/app/Main.kt", "src/lens/Tree.kt"), type("skt").titles)
    assertEquals(listOf("docs/readme.md"), type("dme").titles)
  }

  @Test
  fun aMatchAtTheStartOfAWordComesBeforeOneInsideAWord() {
    list("{}", listOf("unfold", "my-folder", "fold"))
    assertEquals(listOf("fold", "my-folder", "unfold"), type("fold").titles)
  }

  @Test
  fun lettersNextToEachOtherComeBeforeLettersApart() {
    list("{}", listOf("xaxbxcx", "xabcx"))
    assertEquals(listOf("xabcx", "xaxbxcx"), type("abc").titles)
  }

  @Test
  fun lowerCaseMatchesEitherCaseAndUpperCaseOnlyItself() {
    list("{}", listOf("readme", "README"))
    assertEquals(listOf("readme", "README"), type("read").titles)
    assertEquals(listOf("README"), type("READ").titles)
    assertEquals(emptyList(), type("Read").titles)
  }

  @Test
  fun aTitleWhoseLowerCaseIsLongerStillMatchesInEitherCase() {
    list("{}", listOf("İzmir Docs", "Izmir Docs"))
    assertEquals(listOf("İzmir Docs", "Izmir Docs"), type("docs").titles)
    assertEquals(listOf("Izmir Docs"), type("izm").titles)
  }

  // The first letters that match are not always the ones meant: an extension typed after a folder that holds its letters.
  @Test
  fun theLastRunOfLettersCountsWhenItIsBetterThanTheFirst() {
    list("{}", listOf("src/kotlin/App.kt", "src/main/App.kt", "kate/notes.md"))
    assertEquals(listOf("src/main/App.kt", "src/kotlin/App.kt", "kate/notes.md"), type("kt").titles)
  }

  @Test
  fun everyWordOfTheTextMustMatch() {
    list("{}", listOf("nikol docs", "nikol app", "kdv docs"))
    assertEquals(listOf("nikol docs"), type("docs nik").titles)
    assertEquals(listOf("nikol docs", "nikol app", "kdv docs"), type("  ").titles)
  }

  @Test
  fun anItemsKeywordsMatchTooAfterItsTitle() {
    list("""{ items: [{ id: 1, title: "zsh", keywords: ["nikol", "shell"] }, { id: 2, title: "nikol" }, { id: 3, title: "fish", keywords: "nikol" }] }""")
    assertEquals(listOf("nikol", "zsh"), type("nik").titles)
    assertEquals(listOf("zsh"), type("zsh shell").titles)
  }

  @Test
  fun saysWhenNothingMatches() {
    list("""{ empty: "No fruit" }""", fruits)
    val shown = type("zzz")
    assertNull(shown.scroll)
    assertEquals(listOf("No fruit"), shown.notes)
    assertEquals("", key("enter").picked)
  }

  @Test
  fun theArrowsMoveTheSelectionAndGoRoundAtTheEnds() {
    list("{}", fruits)
    assertEquals("banana", key("down").selected)
    val last = key("down")
    assertEquals("cherry", last.selected)
    assertEquals(last.buttons.last().id, last.scroll?.reveal)
    assertEquals("apple", key("down").selected)
    assertEquals("cherry", key("up").selected)
  }

  @Test
  fun pageKeysMoveTenRowsAndStopAtTheEnds() {
    list("{}", (1..25).map { "item $it" })
    assertEquals("item 11", key("pagedown").selected)
    key("pagedown")
    assertEquals("item 25", key("pagedown").selected)
    key("pageup")
    key("pageup")
    assertEquals("item 1", key("pageup").selected)
  }

  @Test
  fun typingSelectsTheBestMatchAgain() {
    list("{}", fruits)
    key("down")
    assertEquals("cherry", type("c").selected)
  }

  @Test
  fun returnGivesTheSelectedItemAsItWasGiven() {
    list("{}", fruits)
    assertEquals("", key("down").picked)
    assertEquals("\"banana\"", key("enter").picked)
  }

  @Test
  fun aClickOnARowGivesItsItem() {
    val shown = list("""{ items: [{ id: 7, title: "Seven", note: "a number", detail: "odd" }, { id: 8 }] }""")
    assertEquals(listOf("Seven", "8"), shown.titles)
    assertEquals(listOf("Seven", "a number", "odd"), texts(shown.buttons[0]))
    val clicked = event("click", """{"id":"${shown.buttons[1].id}"}""")
    assertEquals("""{"id":8}""", clicked.picked)
    assertEquals("8", clicked.selected)
  }

  // The click was sent for the row the user saw; by the time it arrives the items may have changed under it.
  @Test
  fun aClickOnARowWhoseItemHasGoneChoosesNothing() {
    val before = list("{}", fruits)
    val after = event("items", """{"items":["banana","cherry","date"]}""")
    assertEquals(before.buttons[1].id, after.buttons[0].id)
    assertEquals("", event("click", """{"id":"${before.buttons[0].id}"}""").picked)
    assertEquals("\"banana\"", event("click", """{"id":"${before.buttons[1].id}"}""").picked)
    val again = event("items", """{"items":["apple","banana"]}""")
    assertTrue(again.buttons[0].id !in before.buttons.map { it.id } + after.buttons.map { it.id })
  }

  @Test
  fun aClickAfterFilteringGivesTheRowClicked() {
    list("{}", fruits)
    val filtered = type("a")
    assertEquals(listOf("apple", "banana"), filtered.titles)
    assertEquals("\"banana\"", event("click", """{"id":"${filtered.buttons[1].id}"}""").picked)
  }

  @Test
  fun newItemsAreFilteredByTheTextAlreadyTyped() {
    list("{}", fruits)
    type("an")
    val shown = event("items", """{"items":["mango","banana","kiwi"]}""")
    assertEquals(listOf("mango", "banana"), shown.titles)
    assertEquals("banana", shown.selected)
  }

  @Test
  fun eventWorksWhenTakenOffTheList() {
    val source = """
      let picked = "";
      const { event, view } = nikol.chooser({ items: ["apple"], onChoose: (item) => { picked = String(item); } });
      nikol.register({
        event(name, payload) { event(name, payload); },
        render() { return nikol.ui.column([view(), nikol.ui.text(picked)]); },
      });
    """
    assertIs<LensResult.Reply>(engine.load(source))
    engine.dispatch("""{"state":{}}""")
    assertEquals("apple", key("enter").picked)
  }

  @Test
  fun tellsTheLensWhatWasTyped() {
    val source = """
      let typed = "";
      const list = nikol.chooser({ items: ["apple"], onChange: (query) => { typed = query + " of " + list.query; } });
      nikol.register({ render() { return nikol.ui.column([list.view(), nikol.ui.text(typed)]); } });
    """
    assertIs<LensResult.Reply>(engine.load(source))
    engine.dispatch("""{"state":{}}""")
    assertEquals("ap of ap", type("ap").picked)
  }

  @Test
  fun leavesOtherEventsToTheLens() {
    list("{}", fruits)
    assertEquals("", event("click", """{"id":"other"}""").picked)
    assertEquals("", event("change", """{"id":"other","text":"cherry"}""").picked)
    val after = key("tab")
    assertEquals(fruits, after.titles)
    assertEquals("apple", after.selected)
  }

  @Test
  fun drawsOnlyAsManyRowsAsItsLimitAndSaysHowManyAreLeft() {
    val shown = list("{ limit: 3 }", (1..10).map { "item $it" })
    assertEquals(listOf("item 1", "item 2", "item 3"), shown.titles)
    assertEquals(listOf("7 more"), shown.notes)
    key("down")
    key("down")
    assertEquals("item 1", key("down").selected)
    assertEquals(listOf("item 10"), type("10").titles)
  }

  @Test
  fun aLimitOutOfRangeIsBroughtIntoIt() {
    assertEquals(100, list("{ limit: 5000 }", (1..150).map { "item $it" }).titles.size)
    assertEquals(1, list("{ limit: 0 }", fruits).titles.size)
    assertEquals(3, list("""{ limit: "many" }""", fruits).titles.size)
  }

  @Test
  fun isImportedFromTheNikolModule() {
    val source = """
      import { register, chooser, ui } from "nikol";
      const list = chooser({ items: ["apple"] });
      register({ render() { return ui.column([list.view(), ui.text("")]); } });
    """
    assertIs<LensResult.Reply>(engine.load(source))
    assertEquals(listOf("apple"), shown(engine.dispatch("""{"state":{}}""")).titles)
  }

  @Test
  fun theTabsExampleGoesToTheTabPickedAndCloses() {
    assertIs<LensResult.Reply>(engine.load(java.io.File("examples/lenses/tabs/main.js").readText()))
    val state = """{"workspaces":[
      {"id":1,"name":"nikol","tabs":[{"id":3,"name":"Claude Code","place":"nikol","branch":"develop"},{"id":4,"name":"fish","place":null,"branch":null}]},
      {"id":2,"name":"dotfiles","tabs":[{"id":9,"name":"nvim","place":"dotfiles","branch":"main"}]}]}"""
    val opened = lensTree(assertIs<LensResult.Reply>(engine.dispatch("""{"state":$state}""")).json, LensSlot.POPUP)
    val rows = ((assertIs<LensTree.Shown>(opened).node as LensNode.Column).children[0] as LensNode.Column).children.filterIsInstance<LensNode.Scroll>().single().children
    assertEquals(listOf(listOf("Claude Code", "nikol · develop", "nikol"), listOf("fish", "nikol"), listOf("nvim", "dotfiles · main", "dotfiles")), rows.map(::texts))
    engine.dispatch("""{"event":{"name":"change","payload":{"id":"chooser:query","text":"dot"}}}""")
    engine.dispatch("""{"event":{"name":"key","payload":{"key":"enter"}}}""")
    assertEquals(listOf("tab.select" to """{"id":9}""", "lens.popup.close" to "{}"), commands)
  }

  @Test
  fun newItemsKeepTheSelectionWhileItsItemIsStillThere() {
    list("{}", fruits)
    key("down")
    assertEquals("banana", event("items", """{"items":["avocado","banana"]}""").selected)
    assertEquals("avocado", event("items", """{"items":["avocado","blueberry"]}""").selected)
    assertEquals(emptyList(), event("items", """{"items":"none"}""").titles)
  }

  @Test
  fun itemsWithoutAnIdAreLeftOutAndALaterTwinToo() {
    val shown = list("""{ items: ["a", { title: "no id" }, null, "a", { id: "b" }, 3] }""")
    assertEquals(listOf("a", "b", "3"), shown.titles)
  }

  @Test
  fun aLensDrawsItsOwnRows() {
    val shown = list("""{ row: (item, selected) => nikol.ui.text((selected ? "> " : "  ") + item.toUpperCase()) }""", fruits)
    assertEquals(listOf("> APPLE", "  BANANA", "  CHERRY"), shown.titles)
    assertEquals("  APPLE", key("down").titles.first())
  }

  @Test
  fun aLensRanksWithItsOwnMatch() {
    list("""{ match: (query, item) => (item.endsWith(query) ? item.length : null) }""", listOf("ab", "cab", "abc"))
    assertEquals(listOf("cab", "ab"), type("ab").titles)
    assertEquals(listOf("ab", "cab", "abc"), type("").titles)
  }

  @Test
  fun theLensReadsTheTextAndTheSelectedItem() {
    list("{}", fruits)
    type("an")
    assertEquals("""{"query":"an","selected":"banana"}""", event("read", "{}").picked)
    type("zzz")
    assertEquals("""{"query":"zzz","selected":null}""", event("read", "{}").picked)
  }

  @Test
  fun aLongIdTitleNoteAndDetailAreCut() {
    val long = "x".repeat(5_000)
    val shown = list("""{ id: "$long", items: [{ id: 1, title: "$long", note: "$long", detail: "$long" }] }""")
    assertEquals(64 + ":query".length, shown.field.id.length)
    assertEquals(listOf(400, 400, 400), texts(shown.buttons.single()).map { it.length })
    assertEquals(1, event("change", buildJsonObject { put("id", shown.field.id); put("text", "xxx") }.toString()).titles.size)
  }

  @Test
  fun aListWithItsOwnIdTakesOnlyEventsOfThatId() {
    val shown = list("""{ id: "fruit" }""", fruits)
    assertEquals("fruit:query", shown.field.id)
    assertTrue(shown.buttons.all { it.id.startsWith("fruit:row:") })
    assertEquals(fruits, type("an").titles)
    assertEquals(listOf("banana"), event("change", """{"id":"fruit:query","text":"an"}""").titles)
  }

  @Test
  fun withoutMultipleTabDoesNothingAndTheListHasNoChecks() {
    list("{}", fruits)
    val shown = tab()
    assertEquals("apple", shown.selected)
    assertEquals(listOf("apple"), texts(shown.buttons[0]))
    assertEquals("[]", event("checked", "{}").picked)
    assertEquals("\"apple\"", key("enter").picked)
  }

  @Test
  fun tabChecksTheSelectedRowAndMovesDownAndWithShiftUp() {
    list("{ multiple: true }", fruits)
    val first = tab()
    assertEquals(listOf("apple"), first.checks)
    assertEquals("banana", first.at)
    assertEquals(listOf("1 checked"), first.notes)
    val second = tab(shift = true)
    assertEquals(listOf("apple", "banana"), second.checks)
    assertEquals("apple", second.at)
    val third = tab(shift = true)
    assertEquals(listOf("banana"), third.checks)
    assertEquals("apple", third.at)
  }

  // Going round would take the checks off again from the top for someone who holds Tab down; at the end only the last row's check turns.
  @Test
  fun tabStopsAtTheLastRow() {
    list("{ multiple: true }", fruits)
    tab()
    tab()
    val last = tab()
    assertEquals(fruits, last.checks)
    assertEquals("cherry", last.at)
    assertEquals(listOf("apple", "banana"), tab().checks)
  }

  @Test
  fun returnGivesTheCheckedItemsInTheOrderOfTheItems() {
    list("{ multiple: true }", fruits)
    key("down")
    key("down")
    tab()
    key("up")
    key("up")
    tab()
    assertEquals("""["apple","cherry"]""", key("enter").picked)
  }

  @Test
  fun returnWithNothingCheckedGivesTheSelectedItemAloneAndNothingWithoutRows() {
    list("{ multiple: true }", fruits)
    assertEquals("""["banana"]""", key("down").let { key("enter") }.picked)
    list("{ multiple: true }", fruits)
    type("zzz")
    assertEquals("", key("enter").picked)
  }

  @Test
  fun aCheckStaysWhileItsRowIsFilteredOutOrPastTheLimit() {
    list("{ multiple: true, limit: 2 }", fruits)
    tab()
    val filtered = type("cherry")
    assertEquals(emptyList(), filtered.checks)
    assertEquals(listOf("1 checked"), filtered.notes)
    tab()
    val all = type("")
    assertEquals(listOf("apple"), all.checks)
    assertEquals(listOf("1 more", "2 checked"), all.notes)
    assertEquals("""["apple","cherry"]""", key("enter").picked)
  }

  @Test
  fun aClickChecksTheRowAndChoosesNothing() {
    val shown = list("{ multiple: true }", fruits)
    val clicked = event("click", """{"id":"${shown.buttons[1].id}"}""")
    assertEquals("", clicked.picked)
    assertEquals(listOf("banana"), clicked.checks)
    assertEquals("banana", clicked.at)
    assertEquals(emptyList(), event("click", """{"id":"${shown.buttons[1].id}"}""").checks)
  }

  // The click was sent for the row the user saw; it must not check the item that took the row's place.
  @Test
  fun aClickOnARowWhoseItemHasGoneChecksNothing() {
    val shown = list("{ multiple: true }", fruits)
    event("items", """{"items":["cherry","damson"]}""")
    val clicked = event("click", """{"id":"${shown.buttons[0].id}"}""")
    assertEquals(emptyList(), clicked.checks)
    assertEquals("[]", event("checked", "{}").picked)
  }

  // What Return gives is always among the items the lens holds now.
  @Test
  fun newItemsDropTheChecksOfItemsThatLeftAndKeepTheOthers() {
    list("{ multiple: true }", fruits)
    tab()
    tab()
    val changed = event("items", """{"items":["damson","banana"]}""")
    assertEquals(listOf("banana"), changed.checks)
    assertEquals(listOf("1 checked"), changed.notes)
    event("items", """{"items":["apple","banana"]}""")
    assertEquals("""["banana"]""", event("checked", "{}").picked)
  }

  // A popup that stays open after Return would otherwise give the same items again, some of them filtered out of sight.
  @Test
  fun returnTakesTheChecksOffTheItemsItGives() {
    list("{ multiple: true }", fruits)
    tab()
    val given = key("enter")
    assertEquals("""["apple"]""", given.picked)
    assertEquals(emptyList(), given.checks)
    assertEquals(emptyList(), given.notes)
    assertEquals("[]", event("checked", "{}").picked)
  }

  @Test
  fun tabWithAnotherModifierIsLeftToTheLens() {
    list("{ multiple: true }", fruits)
    for (modifier in listOf("ctrl", "alt", "cmd")) {
      val shown = event("key", """{"key":"tab","shift":false,"$modifier":true}""")
      assertEquals(emptyList(), shown.checks)
      assertEquals("apple", shown.at)
    }
  }

  // The lens's own match may throw while new items are ranked; the rows of the items before must not stay to be checked or given.
  @Test
  fun aMatchThatThrowsOnNewItemsLeavesNoRowOfTheOldOnes() {
    val shown = list("""{ multiple: true, match: (query, item) => { if (item === "damson") throw new Error("no"); return 0; } }""", fruits)
    type("a")
    engine.dispatch("""{"event":{"name":"items","payload":{"items":["damson"]}}}""")
    engine.dispatch("""{"event":{"name":"click","payload":{"id":"${shown.buttons[0].id}"}}}""")
    tab()
    assertEquals("[]", event("checked", "{}").picked)
    val given = key("enter")
    assertEquals("[]", given.picked)
    assertEquals(emptyList(), given.buttons)
  }

  // As a lens that lists tabs does: the items are set again with every new state, as new objects with the same ids.
  @Test
  fun checksOnItemsSetAgainAsNewObjectsAreAllGivenAsTheNewObjects() {
    val tabs = """[{"id":3,"title":"fish","detail":"one"},{"id":5,"title":"claude","detail":"one"},{"id":8,"title":"vim","detail":"two"}]"""
    list("{ multiple: true }")
    event("items", """{"items":$tabs}""")
    tab()
    event("items", """{"items":$tabs}""")
    key("down")
    val checked = tab()
    assertEquals(listOf("fish", "vim"), checked.checks)
    assertEquals(listOf("2 checked"), checked.notes)
    event("items", """{"items":${tabs.replace("claude", "✳ claude")}}""")
    assertEquals("""[{"id":3,"title":"fish","detail":"one"},{"id":8,"title":"vim","detail":"two"}]""", key("enter").picked)
  }

  @Test
  fun aLensDrawsItsOwnRowsWithTheirChecks() {
    list("""{ multiple: true, row: (item, selected, checked) => nikol.ui.text((checked ? "[x] " : "[ ] ") + item) }""", fruits)
    assertEquals(listOf("[x] apple", "[ ] banana", "[ ] cherry"), tab().titles)
  }

  @Test
  fun anItemGivenAsAnObjectIsCheckedByItsIdAndGivenBackAsItIs() {
    list("""{ multiple: true, items: [{ id: 7, title: "Seven", note: "a number" }, { id: 8 }] }""")
    val shown = tab()
    assertEquals(listOf("✓", "Seven", "a number"), texts(shown.buttons[0]))
    assertEquals("""[{"id":7,"title":"Seven","note":"a number"}]""", key("enter").picked)
  }

  @Test
  fun tenThousandItemsKeepTheirRanking() {
    list("{}")
    event("items", buildJsonObject { put("items", kotlinx.serialization.json.JsonArray((1..10_000).map { JsonPrimitive("github.com/mataku/project-$it/src/main/kotlin/File$it.kt") })) }.toString())
    assertEquals(50, type("s").titles.size)
    assertEquals("github.com/mataku/project-4242/src/main/kotlin/File4242.kt", type("pro4242 kt").titles.first())
  }

  @Test
  fun onlyTheFirstHundredCharactersTypedAreRead() {
    list("{}", fruits)
    assertEquals(listOf("banana"), type("b" + " ".repeat(120) + "zzz").titles)
  }

  @Test
  fun wordsPastTheEighthAreNotMatched() {
    list("{}", fruits)
    assertEquals(listOf("banana"), type("a a a a a a a b").titles)
    assertEquals(listOf("apple", "banana"), type("a a a a a a a a zzz").titles)
  }
}

private fun texts(node: LensNode): List<String> = when (node) {
  is LensNode.Text -> listOf(node.text)
  is LensNode.Button -> node.children.flatMap(::texts)
  is LensNode.Row -> node.children.flatMap(::texts)
  is LensNode.Column -> node.children.flatMap(::texts)
  else -> emptyList()
}
