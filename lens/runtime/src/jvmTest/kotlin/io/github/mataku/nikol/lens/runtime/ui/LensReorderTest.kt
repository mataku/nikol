package io.github.mataku.nikol.lens.runtime.ui

import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import io.github.mataku.nikol.lens.runtime.LensNode
import io.github.mataku.nikol.settings.core.terminal.Theme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.mataku.nikol.ui.core.LocalInterfaceText
import io.github.mataku.nikol.ui.core.opaque
import org.jetbrains.skia.Bitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlin.coroutines.CoroutineContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalComposeUiApi::class)
class LensReorderTest {
  private val reordered = mutableListOf<Pair<String, String?>>()
  private val clicked = mutableListOf<String>()
  private val input = LensInput({ _, _ -> }, { _, _ -> }, { id, before -> reordered += id to before })
  private var scene: ImageComposeScene? = null
  private var time = 0L

  // Each column is 30 px tall: a button around a spacer, so that a press on it also reaches a button, as the sidebar's rows do.
  private fun column(id: String, group: String? = "workspaces") = LensNode.Column(listOf(LensNode.Button("button:$id", listOf(LensNode.Spacer(30)))), id = id, reorder = group)

  private fun show(tree: LensNode, given: LensInput? = input) {
    scene = ImageComposeScene(100, 200, Density(1f)) {
      @Composable
      fun content() = NodeView(tree, LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, Color.White), { clicked += it })
      if (given != null) CompositionLocalProvider(LocalLensInput provides given) { content() } else content()
    }
    render()
  }

  private fun render() {
    time += 16_666_667L
    scene!!.render(time)
  }

  private fun drag(fromY: Float, toY: Float) {
    val scene = scene!!
    val pressed = PointerButtons(isPrimaryPressed = true)
    scene.sendPointerEvent(PointerEventType.Move, Offset(50f, fromY))
    scene.sendPointerEvent(PointerEventType.Press, Offset(50f, fromY), buttons = pressed, button = PointerButton.Primary)
    render()
    scene.sendPointerEvent(PointerEventType.Move, Offset(50f, (fromY + toY) / 2), buttons = pressed)
    render()
    scene.sendPointerEvent(PointerEventType.Move, Offset(50f, toY), buttons = pressed)
    render()
    scene.sendPointerEvent(PointerEventType.Release, Offset(50f, toY), buttons = PointerButtons(), button = PointerButton.Primary)
    render()
  }

  @AfterTest
  fun close() {
    scene?.close()
  }

  private val three = LensNode.Column(listOf(column("a"), column("b"), column("c")))

  @Test
  fun aColumnDraggedPastTheNextOneSitsBeforeTheOneAfterIt() {
    show(three)
    drag(15f, 50f)
    assertEquals(listOf<Pair<String, String?>>("a" to "c"), reordered)
  }

  @Test
  fun aColumnDraggedToTheTopSitsBeforeTheFirst() {
    show(three)
    drag(75f, 5f)
    assertEquals(listOf<Pair<String, String?>>("c" to "a"), reordered)
  }

  @Test
  fun aColumnDraggedPastTheLastOneGoesToTheEnd() {
    show(three)
    drag(15f, 190f)
    assertEquals(listOf<Pair<String, String?>>("a" to null), reordered)
  }

  @Test
  fun aDragTakesTheClickFromTheButtonInsideButAClickStillReachesIt() {
    show(three)
    drag(15f, 50f)
    assertEquals(emptyList(), clicked)
    close()
    show(three)
    drag(45f, 46f)
    assertEquals(listOf("button:b"), clicked)
  }

  @Test
  fun columnsInAListReorderToo() {
    show(LensNode.Scroll(listOf(column("a"), column("b"), column("c"))))
    drag(75f, 5f)
    assertEquals(listOf<Pair<String, String?>>("c" to "a"), reordered)
  }

  @Test
  fun aColumnPassesOnlyColumnsOfItsOwnGroup() {
    show(LensNode.Column(listOf(column("a"), column("x", group = "other"), column("b"))))
    drag(15f, 190f)
    assertEquals(listOf<Pair<String, String?>>("a" to null), reordered)
    drag(45f, 190f)
    assertEquals(1, reordered.size)
  }

  private val errorColor = opaque(Theme.DEFAULT.agentMarks.error)

  private fun marked(id: String) = LensNode.Column(listOf(LensNode.Button("button:$id", listOf(LensNode.Dot("status.error", size = 20)), joinBelow = true), LensNode.Spacer(10)), id = id, reorder = "workspaces")

  private fun markTop(): Int {
    val bitmap = Bitmap.makeFromImage(scene!!.render(time))
    return (0 until bitmap.height).first { y -> (0 until bitmap.width).any { x -> bitmap.getColor(x, y) == errorColor } }
  }

  // Going back to the old order first and then jumping to the lens's would undo the slide the user just saw.
  @Test
  fun aDroppedColumnStaysInItsNewPlaceUntilTheLensDrawsTheNewOrder() {
    var tree by mutableStateOf<LensNode>(LensNode.Column(listOf(marked("a"), column("b"), column("c"))))
    scene = ImageComposeScene(100, 200, Density(1f)) {
      CompositionLocalProvider(LocalLensInput provides input) { NodeView(tree, LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, Color.White), { clicked += it }) }
    }
    render()
    val start = markTop()
    drag(15f, 190f)
    repeat(20) { render() }
    val dropped = markTop()
    tree = LensNode.Column(listOf(column("b"), column("c"), marked("a")))
    repeat(20) { render() }
    assertEquals(start + 60, dropped)
    assertEquals(start + 60, markTop())
  }

  // The frame drawn as the column is let go must not show it back where the drag started, which flashed in the app.
  @Test
  fun theFrameAfterTheReleaseDrawsTheColumnWhereItWasLetGo() {
    val effects = Queued()
    val scene = ImageComposeScene(100, 200, Density(1f), coroutineContext = effects) {
      CompositionLocalProvider(LocalLensInput provides input) {
        NodeView(LensNode.Scroll(listOf(marked("a"), column("b"), column("c"))), LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, Color.White), { clicked += it })
      }
    }
    this.scene = scene
    fun frame(): Int {
      effects.runAll()
      time += 16_666_667L
      val bitmap = Bitmap.makeFromImage(scene.render(time))
      return (0 until bitmap.height).first { y -> (0 until bitmap.width).any { x -> bitmap.getColor(x, y) == errorColor } }
    }
    val start = frame()
    val pressed = PointerButtons(isPrimaryPressed = true)
    scene.sendPointerEvent(PointerEventType.Move, Offset(50f, 15f))
    scene.sendPointerEvent(PointerEventType.Press, Offset(50f, 15f), buttons = pressed, button = PointerButton.Primary)
    frame()
    scene.sendPointerEvent(PointerEventType.Move, Offset(50f, 45f), buttons = pressed)
    frame()
    scene.sendPointerEvent(PointerEventType.Move, Offset(50f, 75f), buttons = pressed)
    repeat(20) { frame() }
    val held = frame()
    scene.sendPointerEvent(PointerEventType.Release, Offset(50f, 75f), buttons = PointerButtons(), button = PointerButton.Primary)
    // Drawn before the effects the release started have run, as a window draws the frame that follows a release.
    time += 16_666_667L
    val bitmap = Bitmap.makeFromImage(scene.render(time))
    val released = (0 until bitmap.height).first { y -> (0 until bitmap.width).any { x -> bitmap.getColor(x, y) == errorColor } }
    assertEquals(start + 60, held)
    assertEquals(held, released)
  }

  /** Runs what is dispatched to it only when asked, between frames, so that a frame can be drawn before the effects a change started. */
  private class Queued : CoroutineDispatcher() {
    private val tasks = ArrayDeque<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
      tasks.addLast(block)
    }

    fun runAll() {
      while (tasks.isNotEmpty()) tasks.removeFirst().run()
    }
  }

  @Test
  fun nothingReordersWhereNoReorderCanGo() {
    show(three, given = null)
    drag(15f, 190f)
    assertEquals(emptyList(), reordered)
  }

  // A popup and the footer get the lens's input without reorder: they have no room to drag in.
  @Test
  fun nothingReordersWithAnInputThatTakesNoReorder() {
    show(three, given = input.withoutReorder())
    drag(15f, 190f)
    assertEquals(emptyList(), reordered)
  }

  // A heading of 30 px and two columns, twice, as the sidebar's sections of workspaces.
  private fun section(id: String, vararg columns: String) = LensNode.Column(listOf(LensNode.Spacer(30)) + columns.map { column(it, group = id) }, id = id, reorder = "sections")

  @Test
  fun aColumnInsideAnotherOneIsDraggedAlone() {
    show(LensNode.Scroll(listOf(section("s", "a", "b"), section("t", "c", "d"))))
    drag(45f, 80f)
    assertEquals(listOf<Pair<String, String?>>("a" to null), reordered)
  }

  @Test
  fun aColumnThatHoldsOthersIsDraggedByWhatIsNoneOfThem() {
    show(LensNode.Scroll(listOf(section("s", "a", "b"), section("t", "c", "d"))))
    drag(15f, 150f)
    assertEquals(listOf<Pair<String, String?>>("s" to null), reordered)
  }

  // Ten columns of 30 px under a heading, in a list of 200: the last is out of view until the drag scrolls the list.
  @OptIn(ExperimentalTestApi::class)
  @Test
  fun aColumnInsideAnotherOneIsDraggedToAPlaceTheListHasToScrollTo() = runComposeUiTest {
    val tree = LensNode.Scroll(listOf(section("s", *Array(10) { "c$it" }), section("t", "x")))
    setContent {
      CompositionLocalProvider(LocalDensity provides Density(1f), LocalLensInput provides input) {
        Box(Modifier.size(100.dp, 200.dp)) { NodeView(tree, LensColors(Theme.DEFAULT), LocalInterfaceText.current.style(13f, Color.White), {}) }
      }
    }
    onRoot().performMouseInput {
      moveTo(Offset(50f, 45f))
      press()
      moveTo(Offset(50f, 120f))
      moveTo(Offset(50f, 195f))
    }
    mainClock.advanceTimeBy(3_000)
    onRoot().performMouseInput { release() }
    waitForIdle()
    assertEquals(listOf<Pair<String, String?>>("c0" to null), reordered)
  }
}
