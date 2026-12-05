package io.github.mataku.nikol.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.mataku.nikol.lens.ColumnAlign
import io.github.mataku.nikol.lens.LensNode
import io.github.mataku.nikol.lens.RowAlign
import io.github.mataku.nikol.lens.ScrollOrientation
import io.github.mataku.nikol.terminal.Theme
import io.github.mataku.nikol.ui.mac.MacColors
import org.jetbrains.skia.Bitmap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LensComponentsTest {
  private val doneColor = opaque(Theme.DEFAULT.agentMarks.unread)
  private val blockedColor = opaque(Theme.DEFAULT.agentMarks.blocked)
  private val accent = MacColors.from(Theme.DEFAULT).accent.toArgb()

  private class Sent {
    val selected = mutableListOf<Pair<String, String>>()
    val changed = mutableListOf<Pair<String, Int>>()
    val clicked = mutableListOf<String>()
    val opened = mutableListOf<String>()
    val input = LensInput({ id, item -> selected += id to item }, { id, value -> changed += id to value })
  }

  private fun scene(width: Int, height: Int, sent: Sent = Sent(), content: @Composable (onClick: (String) -> Unit) -> Unit) =
    ImageComposeScene(width, height, Density(1f)) {
      CompositionLocalProvider(LocalLensInput provides sent.input, LocalLensOpenLink provides { sent.opened += it }) { content { sent.clicked += it } }
    }

  @Composable
  private fun node(tree: LensNode, onClick: (String) -> Unit = {}, modifier: Modifier = Modifier) =
    NodeView(tree, LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, Color.White), onClick, modifier)

  private fun ImageComposeScene.bitmap(): Bitmap = Bitmap.makeFromImage(render())

  // A scroll moves over frames, so the scene draws a second of them before it is read.
  private fun ImageComposeScene.settled(): Bitmap {
    var last = render(0)
    for (frame in 1..60) last = render(frame * 16_666_667L)
    return Bitmap.makeFromImage(last)
  }

  private fun ImageComposeScene.click(x: Float, y: Float) {
    sendPointerEvent(PointerEventType.Press, Offset(x, y), buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
    sendPointerEvent(PointerEventType.Release, Offset(x, y), buttons = PointerButtons(), button = PointerButton.Primary)
  }

  private fun Bitmap.pointsOf(color: Int) = (0 until height).flatMap { y -> (0 until width).filter { x -> getColor(x, y) == color }.map { it to y } }

  private fun dots(count: Int, last: String = "status.done") =
    (1..count).map { LensNode.Button("b$it", listOf(LensNode.Dot(if (it == count) last else "status.blocked", size = 10))) }

  @Test
  fun aHorizontalScrollMovesSidewaysUnderTheTrackpad() {
    val scene = scene(100, 40) { node(LensNode.Scroll(dots(20), gap = 8, orientation = ScrollOrientation.HORIZONTAL)) }
    assertFalse(scene.bitmap().pointsOf(doneColor).isNotEmpty(), "the last dot shows before the list scrolls")
    scene.sendPointerEvent(PointerEventType.Scroll, Offset(50f, 10f), scrollDelta = Offset(40f, 0f))
    val shown = scene.settled().pointsOf(doneColor).isNotEmpty()
    scene.close()
    assertTrue(shown, "the list did not scroll to its end")
  }

  @Test
  fun rowsItemsAndDisclosuresInAHorizontalScrollDrawAtTheWidthOfWhatTheyHold() {
    val parts = listOf(
      LensNode.Row(listOf(LensNode.Column(listOf(LensNode.Dot("status.done", size = 10))), LensNode.Text("Alpha"), LensNode.Fill)),
      LensNode.Item("Beta", dot = LensNode.Dot("status.blocked", size = 10)),
      LensNode.Disclosure("d", false, listOf(LensNode.Text("Gamma"))),
    )
    val scene = scene(300, 60) { node(LensNode.Scroll(parts, gap = 8, orientation = ScrollOrientation.HORIZONTAL)) }
    val bitmap = scene.bitmap().also { scene.close() }
    assertTrue(bitmap.pointsOf(doneColor).isNotEmpty(), "the row's dot is not drawn")
    assertTrue(bitmap.pointsOf(blockedColor).isNotEmpty(), "the item's dot is not drawn")
  }

  @Test
  fun aHorizontalScrollInARowLeavesRoomForWhatFollowsIt() {
    val list = LensNode.Scroll(dots(20, last = "status.blocked"), gap = 8, orientation = ScrollOrientation.HORIZONTAL)
    val scene = scene(120, 40) { node(LensNode.Row(listOf(list, LensNode.Dot("status.done", size = 10))), modifier = Modifier.size(120.dp, 40.dp)) }
    val done = scene.bitmap().pointsOf(doneColor).also { scene.close() }
    assertTrue(done.isNotEmpty(), "the dot after the list was pushed out of the row")
    assertTrue(done.maxOf { it.first } >= 108, "the dot ends at ${done.maxOf { it.first }} px, not at the row's end")
  }

  @Test
  fun aColumnPlacesItsChildrenAtTheEndItIsGiven() {
    fun dotX(align: ColumnAlign): Int {
      val scene = scene(100, 40) { node(LensNode.Column(listOf(LensNode.Dot("status.done", size = 10)), align = align), modifier = Modifier.size(100.dp, 40.dp)) }
      return scene.bitmap().pointsOf(doneColor).minOf { it.first }.also { scene.close() }
    }
    val start = dotX(ColumnAlign.START)
    assertTrue(dotX(ColumnAlign.CENTER) - start in 44..46, "centred at ${dotX(ColumnAlign.CENTER)}")
    assertEquals(start + 90, dotX(ColumnAlign.END))
  }

  // A column is only as wide as what it holds, so one that places its children at the end must first take the width it is given.
  @Test
  fun aColumnInsideAColumnTakesTheWidthToPlaceItsChildrenAtTheEnd() {
    val inner = LensNode.Column(listOf(LensNode.Dot("status.done", size = 10)), align = ColumnAlign.END)
    val scene = scene(100, 40) { node(LensNode.Column(listOf(LensNode.Text("a"), inner)), modifier = Modifier.size(100.dp, 40.dp)) }
    val done = scene.bitmap().pointsOf(doneColor).also { scene.close() }
    assertTrue(done.maxOf { it.first } >= 98, "the dot ends at ${done.maxOf { it.first }} px, not at the column's end")
  }

  @Test
  fun aRowAlignedToTheBottomPutsAShortChildAtTheBottomOfATallOne() {
    val tall = LensNode.Column(listOf(LensNode.Dot("status.blocked", size = 10), LensNode.Spacer(40), LensNode.Dot("status.blocked", size = 10)))
    val scene = scene(100, 100) { node(LensNode.Row(listOf(tall, LensNode.Dot("status.done", size = 10)), align = RowAlign.BOTTOM)) }
    val bitmap = scene.bitmap().also { scene.close() }
    assertEquals(bitmap.pointsOf(blockedColor).maxOf { it.second }, bitmap.pointsOf(doneColor).maxOf { it.second })
  }

  private val tabs = LensNode.Tabs("filter", "all", listOf(LensNode.Choice("all", "All"), LensNode.Choice("unread", "Unread")))

  @Test
  fun aClickOnAnotherTabSendsItsItemAndOneOnTheSelectedTabSendsNothing() {
    val sent = Sent()
    val scene = scene(200, 40, sent) { node(tabs) }
    scene.render()
    scene.click(6f, 12f)
    scene.click(60f, 12f)
    scene.close()
    assertEquals(listOf("filter" to "unread"), sent.selected)
  }

  @Test
  fun aClickOnATabLeavesTheFocusWhereItWas() {
    assertTrue(focusStaysAfter(60f, 12f) { node(tabs) })
  }

  private fun focusStaysAfter(x: Float, y: Float, part: @Composable () -> Unit): Boolean {
    val terminal = FocusRequester()
    var terminalFocused = false
    val scene = scene(240, 200) {
      Column {
        part()
        Box(Modifier.size(20.dp).focusRequester(terminal).onFocusChanged { terminalFocused = it.isFocused }.focusable())
      }
      LaunchedEffect(Unit) { terminal.requestFocus() }
    }
    scene.render()
    assertTrue(terminalFocused, "focused before the click")
    scene.click(x, y)
    scene.render()
    return terminalFocused.also { scene.close() }
  }

  @Test
  fun aClickOnACheckboxsLabelSendsItsId() {
    val sent = Sent()
    val scene = scene(200, 40, sent) { onClick -> node(LensNode.Checkbox("done:1", false, "Write tests"), onClick) }
    scene.render()
    scene.click(60f, 8f)
    scene.close()
    assertEquals(listOf("done:1"), sent.clicked)
    assertTrue(focusStaysAfter(6f, 8f) { node(LensNode.Checkbox("done:1", false, "Write tests")) })
  }

  @Test
  fun aCheckedCheckboxIsFilledWithTheAccentColor() {
    fun accentShown(checked: Boolean): Boolean {
      val scene = scene(40, 20) { node(LensNode.Checkbox("c", checked)) }
      return scene.bitmap().pointsOf(accent).isNotEmpty().also { scene.close() }
    }
    assertTrue(accentShown(checked = true))
    assertFalse(accentShown(checked = false))
  }

  @Test
  fun aCircularProgressFillsItsValueClockwiseFromTheTop() {
    val scene = scene(40, 40) { node(LensNode.CircularProgress(0.25, size = 40, color = "status.done")) }
    val bitmap = scene.bitmap().also { scene.close() }
    assertEquals(doneColor, bitmap.getColor(32, 8), "no arc in the first quarter")
    assertTrue(bitmap.getColor(8, 32) != doneColor, "the arc reaches the third quarter")
  }

  @Test
  fun draggingASliderSendsItsValuesOnItsSteps() {
    val sent = Sent()
    val scene = scene(220, 40, sent) { node(LensNode.Slider("size", 0, min = 0, max = 50, step = 5)) }
    scene.render()
    scene.sendPointerEvent(PointerEventType.Press, Offset(100f, 10f), buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
    scene.sendPointerEvent(PointerEventType.Move, Offset(190f, 10f), buttons = PointerButtons(isPrimaryPressed = true))
    scene.sendPointerEvent(PointerEventType.Release, Offset(190f, 10f), buttons = PointerButtons(), button = PointerButton.Primary)
    val filled = scene.bitmap().pointsOf(accent).maxOf { it.first }
    scene.close()
    assertEquals(listOf("size" to 25, "size" to 50), sent.changed)
    assertTrue(filled >= 170, "the knob went back to the lens's value: the track is filled to $filled px")
  }

  // The lens answers the first value of a drag while the pointer is already further on; the knob must not go back to that answer.
  @Test
  fun aSlidersKnobStaysUnderThePointerWhileTheLensAnswersLate() {
    var node by mutableStateOf(LensNode.Slider("size", 0, min = 0, max = 50, step = 5))
    val scene = scene(220, 40) { node(node) }
    scene.render()
    scene.sendPointerEvent(PointerEventType.Press, Offset(100f, 10f), buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
    scene.sendPointerEvent(PointerEventType.Move, Offset(190f, 10f), buttons = PointerButtons(isPrimaryPressed = true))
    node = node.copy(value = 25)
    val whileDragged = scene.bitmap().pointsOf(accent).maxOf { it.first }
    scene.sendPointerEvent(PointerEventType.Release, Offset(190f, 10f), buttons = PointerButtons(), button = PointerButton.Primary)
    node = node.copy(value = 50)
    val answered = scene.bitmap().pointsOf(accent).maxOf { it.first }
    node = node.copy(value = 0)
    val changedByTheLens = scene.bitmap().pointsOf(accent).maxOfOrNull { it.first } ?: 0
    scene.close()
    assertTrue(whileDragged >= 170, "the knob went back to the lens's late answer: the track is filled to $whileDragged px")
    assertTrue(answered >= 170, "the knob left the value the lens agreed to: $answered px")
    assertTrue(changedByTheLens < 60, "the knob did not follow a value the lens set itself: $changedByTheLens px")
  }

  @Test
  fun aSlidersKnobFollowsTheLensOnceItAnswersTheDrag() {
    var node by mutableStateOf(LensNode.Slider("size", 0, min = 0, max = 50, step = 5))
    val scene = scene(220, 40) { node(node) }
    scene.render()
    scene.sendPointerEvent(PointerEventType.Press, Offset(190f, 10f), buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
    scene.sendPointerEvent(PointerEventType.Release, Offset(190f, 10f), buttons = PointerButtons(), button = PointerButton.Primary)
    scene.render()
    node = node.copy(value = 50)
    scene.render()
    node = node.copy(value = 0)
    val reset = scene.bitmap().pointsOf(accent).maxOfOrNull { it.first } ?: 0
    scene.close()
    assertTrue(reset < 30, "the knob stayed where it was dragged after the lens set its value back: $reset px")
  }

  @Test
  fun draggingASliderLeavesTheFocusWhereItWas() {
    assertTrue(focusStaysAfter(100f, 10f) { node(LensNode.Slider("size", 0)) })
  }

  private val select = LensNode.Select("folder", "a", listOf(LensNode.Choice("a", "Alpha"), LensNode.Choice("b", "Beta")))

  @Test
  fun choosingInASelectSendsTheItemAndLeavesTheFocusWhereItWas() {
    val sent = Sent()
    val terminal = FocusRequester()
    var terminalFocused = false
    val scene = scene(240, 200, sent) {
      Column {
        node(select)
        Box(Modifier.size(20.dp).focusRequester(terminal).onFocusChanged { terminalFocused = it.isFocused }.focusable())
      }
      LaunchedEffect(Unit) { terminal.requestFocus() }
    }
    scene.render()
    scene.click(40f, 12f)
    scene.render()
    val listed = scene.bitmap()
    val beta = (24 until listed.height).first { y -> (0 until 160).count { x -> listed.getColor(x, y) != listed.getColor(200, y) } > 4 && y > 40 }
    scene.click(40f, beta + 4f)
    scene.render()
    val focused = terminalFocused
    scene.close()
    assertEquals(listOf("folder" to "b"), sent.selected)
    assertTrue(focused, "the select took the focus")
  }

  @Test
  fun aClickOutsideASelectsListClosesIt() {
    val sent = Sent()
    val scene = scene(240, 200, sent) {
      Column {
        node(select)
        Box(Modifier.size(20.dp))
      }
    }
    scene.render()
    scene.click(40f, 12f)
    scene.render()
    val listed = scene.bitmap()
    val beta = (41 until listed.height).first { y -> (0 until 160).count { x -> listed.getColor(x, y) != listed.getColor(200, y) } > 4 }
    scene.click(220f, 190f)
    scene.render()
    scene.click(40f, beta + 4f)
    scene.close()
    assertEquals(emptyList(), sent.selected)
  }

  @Test
  fun aLinkOpensItsUrlAndOneWithoutAnHttpsUrlOpensNothing() {
    val sent = Sent()
    val scene = scene(200, 40, sent) {
      Column {
        node(LensNode.Link("Docs", "https://example.com"))
        node(LensNode.Link("Home", null))
      }
    }
    scene.render()
    scene.click(10f, 8f)
    scene.click(10f, 26f)
    scene.close()
    assertEquals(listOf("https://example.com"), sent.opened)
  }

  @Test
  fun partsThatSendMoreThanAClickDrawWithoutAPlaceToSendIt() {
    val scene = ImageComposeScene(240, 120, Density(1f)) {
      Column {
        node(tabs)
        node(select)
        node(LensNode.Slider("s", 3))
      }
    }
    scene.render()
    scene.click(60f, 12f)
    scene.close()
  }
}
