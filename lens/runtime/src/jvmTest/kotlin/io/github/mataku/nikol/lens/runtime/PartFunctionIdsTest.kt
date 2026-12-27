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

/** A part's function is found by the id Nikol sends back, which for some parts is the lens's id cut short: every part must still reach its function. */
class PartFunctionIdsTest {
  private val ran = mutableListOf<String>()
  private val host = object : LensHost {
    override fun readTextFile(path: String): String? = null

    override fun listFolder(path: String): String? = null

    override fun watchFolder(path: String) {}

    override fun timerAfter(millis: Long, id: String) {}

    override fun run(name: String, argsJson: String) {
      ran += name
    }
  }
  private val engines = mutableListOf<QuickJsEngine>()

  @AfterTest
  fun close() = engines.forEach { it.close() }

  private val long = "p".repeat(101)
  private val longItem = "i".repeat(101)

  private class Sent(val id: String, val item: String? = null)

  private fun reaches(part: String, event: String, slot: LensSlot = LensSlot.SIDEBAR, sent: (LensNode) -> Sent) {
    val engine = QuickJsEngine(host, LensLimits()).also { engines += it }
    val source = """
      const ran = () => nikol.run("ran");
      const id = ${JsonPrimitive(long)};
      const item = ${JsonPrimitive(longItem)};
      nikol.register({ render() { return $part; } });
    """
    assertIs<LensResult.Reply>(engine.load(source), part)
    val reply = assertIs<LensResult.Reply>(engine.dispatch("""{"state":{}}"""), part).json
    val kept = sent(assertIs<LensTree.Shown>(lensTree(reply, slot), reply).node)
    val payload = buildJsonObject {
      put("id", kept.id)
      kept.item?.let { put("item", it) }
    }
    ran.clear()
    assertIs<LensResult.Reply>(engine.dispatch("""{"event":{"name":"$event","payload":$payload}}"""), part)
    assertEquals(listOf("ran"), ran, "$part with the id Nikol kept, ${kept.id.length} characters")
  }

  @Test
  fun aClickReachesEveryPartThatTakesOne() {
    reaches("nikol.ui.button(id, [], { onClick: ran })", "click") { Sent((it as LensNode.Button).id) }
    reaches("nikol.ui.closeButton(id, { onClick: ran })", "click") { Sent((it as LensNode.CloseButton).id) }
    reaches("nikol.ui.disclosure(id, true, [], { onClick: ran })", "click") { Sent((it as LensNode.Disclosure).id) }
    reaches("nikol.ui.switch(id, true, { onClick: ran })", "click") { Sent((it as LensNode.Switch).id) }
    reaches("nikol.ui.checkbox(id, true, null, { onClick: ran })", "click") { Sent((it as LensNode.Checkbox).id) }
  }

  @Test
  fun aChoiceReachesTabsAndASelect() {
    val items = """[{ id: "a", label: "A" }]"""
    reaches("nikol.ui.tabs(id, 'a', $items, { onSelect: ran })", "select") { Sent((it as LensNode.Tabs).id, "a") }
    reaches("nikol.ui.select(id, 'a', $items, { onSelect: ran })", "select") { Sent((it as LensNode.Select).id, "a") }
  }

  @Test
  fun aChangeReachesASliderAndATextField() {
    reaches("nikol.ui.slider(id, 1, { onChange: ran })", "change") { Sent((it as LensNode.Slider).id) }
    reaches("nikol.ui.textField(id, '', { onChange: ran })", "change", LensSlot.POPUP) { Sent((it as LensNode.TextField).id) }
  }

  @Test
  fun aSubmitAndACancelReachATextField() {
    reaches("nikol.ui.textField(id, '', { onSubmit: ran })", "submit") { Sent((it as LensNode.TextField).id) }
    reaches("nikol.ui.textField(id, '', { onCancel: ran })", "cancel") { Sent((it as LensNode.TextField).id) }
  }

  @Test
  fun aReorderReachesItsColumn() {
    reaches("nikol.ui.column([], { id, reorder: 'rows', onReorder: ran })", "reorder") { Sent((it as LensNode.Column).id!!) }
  }

  @Test
  fun aMenuItemIsReachedUnderAButtonAndAMenuButton() {
    val items = "[{ id: item, label: 'Close', onClick: ran }]"
    reaches("nikol.ui.button(id, [], { menu: $items })", "menu") { node -> (node as LensNode.Button).let { Sent(it.id, it.menu.single().id) } }
    reaches("nikol.ui.menuButton(id, [], { items: $items })", "menu") { node -> (node as LensNode.MenuButton).let { Sent(it.id, it.items.single().id) } }
  }
}
