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

  private fun shown(result: LensResult): Shown {
    val reply = assertIs<LensResult.Reply>(result, "$result").json
    val tree = assertIs<LensTree.Shown>(lensTree(reply, LensSlot.POPUP), reply)
    return Shown(tree.node as LensNode.Column)
  }

  private fun list(options: String, items: List<String>? = null): Shown {
    val given = items?.joinToString(",", "[", "]") { JsonPrimitive(it).toString() }
    val source = """
      const list = nikol.chooser($options);
      ${if (given == null) "" else "list.items = $given;"}
      let picked = "";
      nikol.register({
        event(name, payload) {
          if (name === "items") list.items = payload.items;
          const item = list.event(name, payload);
          if (item !== null) picked = JSON.stringify(item);
          if (name === "read") picked = JSON.stringify({ query: list.query, selected: list.selected });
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
      const { event, view } = nikol.chooser({ items: ["apple"] });
      let picked = "";
      nikol.register({
        event(name, payload) { picked = String(event(name, payload)); },
        render() { return nikol.ui.column([view(), nikol.ui.text(picked)]); },
      });
    """
    assertIs<LensResult.Reply>(engine.load(source))
    engine.dispatch("""{"state":{}}""")
    assertEquals("apple", key("enter").picked)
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
