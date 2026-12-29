package io.github.mataku.nikol.app.view

import io.github.mataku.nikol.terminal.runtime.engine.LinkTarget
import io.github.mataku.nikol.app.state.Axis
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.engine.Autoscroll
import io.github.mataku.nikol.terminal.runtime.engine.Frame
import io.github.mataku.nikol.terminal.runtime.engine.GridPoint
import io.github.mataku.nikol.terminal.runtime.engine.KeyInput
import io.github.mataku.nikol.terminal.runtime.engine.KeyMods
import io.github.mataku.nikol.terminal.runtime.engine.MouseAction
import io.github.mataku.nikol.terminal.runtime.engine.MouseButton
import io.github.mataku.nikol.terminal.runtime.engine.RowData
import io.github.mataku.nikol.terminal.runtime.engine.Scrollbar
import kotlinx.coroutines.channels.Channel
import java.awt.Canvas
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import kotlinx.coroutines.channels.ReceiveChannel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class TerminalViewStateTest {
  private class FakeTerminal : ViewedTerminal {
    val reads = ArrayList<Boolean>()
    val inputs = ArrayList<String>()
    val calls = ArrayList<String>()
    val resizes = ArrayList<Triple<GridSize, Int, Int>>()
    var cursor = 0 to 0
    var scrollbar = Scrollbar.NONE
    val scrolledTo = ArrayList<Long>()

    override val changed: ReceiveChannel<Unit> = Channel(Channel.CONFLATED)
    override var autoscroll = Autoscroll.NONE

    override fun readFrame(all: Boolean, onRow: (y: Int, row: RowData) -> Unit): Frame {
      reads += all
      return Frame(10, 5, cursor.first, cursor.second, true, 0, 0, scrollbar = scrollbar)
    }

    override fun scrollToRow(row: Long) {
      scrolledTo += row
    }

    var sendsKeys = true

    override fun key(input: KeyInput): Boolean = sendsKeys

    override fun input(bytes: ByteArray) {
      inputs += bytes.decodeToString()
    }

    override fun resize(size: GridSize, cellWidth: Int, cellHeight: Int) {
      resizes += Triple(size, cellWidth, cellHeight)
    }

    override var isMouseTracking = false

    override fun mouse(action: MouseAction, button: MouseButton?, mods: Int, at: GridPoint, anyButtonPressed: Boolean): Boolean {
      calls += "mouse $action $button"
      return true
    }

    override fun wheel(rows: Int, at: GridPoint, mods: Int) = Unit

    override fun selectPress(at: GridPoint, timeNanos: Long) {
      calls += "selectPress"
    }

    override fun selectDrag(at: GridPoint) {
      calls += "selectDrag"
    }

    override fun selectRelease(at: GridPoint) {
      calls += "selectRelease"
    }

    override fun selectAutoscroll(at: GridPoint) = Unit

    var link: LinkTarget? = null
    val linksAsked = ArrayList<GridPoint>()

    override fun linkAt(at: GridPoint): LinkTarget? {
      linksAsked += at
      return link
    }
  }

  private val terminal = FakeTerminal()
  private val cells = CellMetrics(width = 8.4f, height = 17f, inset = 8f)
  private val commands = ArrayList<Command>()
  private val bar = ScrollbarMetrics(stripWidth = 8f, thumbWidth = 4f, edgeGap = 4f, margin = 4f, minThumb = 20f)
  private val state = TerminalViewState(terminal, cells, onCommand = { commands += it }, scrollbar = bar).also { it.resize(100, 108) }

  private fun withScrollback() {
    terminal.scrollbar = Scrollbar(total = 20, offset = 0, length = 5)
    state.readFrame { _, _ -> }
  }

  @Test
  fun lettingGoOfASelectionTellsTheStore() {
    val at = GridPoint(1, 0, 10.0, 5.0)
    state.pointer.press(MouseButton.LEFT, at, 0, 1)
    state.pointer.release(MouseButton.LEFT, at, 0)
    assertEquals(listOf<Command>(Command.SelectionFinished), commands)
  }

  @Test
  fun aKeyPressAndCommittedTextSayTheUserTypedButAReleaseAndAShortcutDoNot() {
    var typed = 0
    val view = TerminalViewState(terminal, cells, onCommand = {}, onTyped = { typed++ })
    view.keys.key(KeyEvent(Canvas(), KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_ENTER, '\n'))
    assertEquals(1, typed)
    view.keys.key(KeyEvent(Canvas(), KeyEvent.KEY_RELEASED, 0, 0, KeyEvent.VK_ENTER, '\n'))
    view.keys.key(KeyEvent(Canvas(), KeyEvent.KEY_PRESSED, 0, InputEvent.META_DOWN_MASK, KeyEvent.VK_D, 'd'))
    assertEquals(1, typed)
    view.composition.commit("日本")
    assertEquals(2, typed)
  }

  @Test
  fun aKeyThatSendsNothingIsNotTyping() {
    var typed = 0
    terminal.sendsKeys = false
    TerminalViewState(terminal, cells, onCommand = {}, onTyped = { typed++ }).keys.key(KeyEvent(Canvas(), KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_F13, KeyEvent.CHAR_UNDEFINED))
    assertEquals(0, typed)
  }

  @Test
  fun theFirstFrameReadsEveryRowAndLaterFramesOnlyChangedOnes() {
    state.readFrame { _, _ -> }
    state.readFrame { _, _ -> }
    state.readFrame { _, _ -> }
    assertEquals(listOf(true, false, false), terminal.reads)
  }

  @Test
  fun aNewStateForTheSameTerminalReadsEveryRowAgain() {
    state.readFrame { _, _ -> }
    TerminalViewState(terminal, cells, onCommand = {}).readFrame { _, _ -> }
    assertEquals(listOf(true, true), terminal.reads)
  }

  @Test
  fun theViewSizeBecomesTheGridSizeWithWholePixelCells() {
    state.resize(800, 400)
    assertEquals(Triple(GridSize(93, 22), 8, 17), terminal.resizes.last())
  }

  @Test
  fun aSplitKeyLeavesTheSizeToTheStoreAsTheMenuDoes() {
    state.resize(800, 400)
    state.keys.key(KeyEvent(Canvas(), KeyEvent.KEY_PRESSED, 0, InputEvent.META_DOWN_MASK, KeyEvent.VK_D, 'd'))
    assertEquals(listOf<Command>(Command.SplitPane(Axis.HORIZONTAL, null)), commands)
  }

  @Test
  fun aClickOnAPaneWithoutFocusOnlyFocusesIt() {
    var focusRequests = 0
    val pane = TerminalViewState(terminal, cells, onCommand = { commands += it }, onFocusPane = { focusRequests++ }).also { it.resize(100, 108) }
    pane.focusedPane = false
    pane.press(MouseButton.LEFT, 10f, 20f, 0, 1)
    pane.move(30f, 20f, 0)
    pane.release(MouseButton.LEFT, 30f, 20f, 0)
    assertEquals(1, focusRequests)
    assertEquals(emptyList(), terminal.calls)
    pane.focusedPane = true
    pane.press(MouseButton.LEFT, 10f, 20f, 0, 2)
    assertEquals(listOf("selectPress"), terminal.calls)
  }

  @Test
  fun anOptionClickOnALinkOpensItInsteadOfSelecting() {
    val opened = ArrayList<LinkTarget>()
    val view = TerminalViewState(terminal, cells, onCommand = {}, onOpenLink = { opened += it }).also { it.resize(100, 108) }
    terminal.link = LinkTarget("https://example.com", confirm = false)
    view.press(MouseButton.LEFT, 30f, 30f, KeyMods.ALT, 1)
    view.release(MouseButton.LEFT, 30f, 30f, KeyMods.ALT)
    assertEquals(listOf(LinkTarget("https://example.com", confirm = false)), opened)
    assertEquals(cells.pointAt(30f, 30f), terminal.linksAsked.single())
    assertEquals(emptyList(), terminal.calls)
  }

  @Test
  fun anOptionClickOnALinkOpensItWhileTheProgramReadsTheMouse() {
    val opened = ArrayList<LinkTarget>()
    val view = TerminalViewState(terminal, cells, onCommand = {}, onOpenLink = { opened += it }).also { it.resize(100, 108) }
    terminal.isMouseTracking = true
    terminal.link = LinkTarget("https://example.com", confirm = false)
    view.press(MouseButton.LEFT, 30f, 30f, KeyMods.ALT, 1)
    view.release(MouseButton.LEFT, 30f, 30f, KeyMods.ALT)
    assertEquals(1, opened.size)
    assertEquals(emptyList(), terminal.calls)
  }

  @Test
  fun anOptionClickBesideALinkSelectsAsUsual() {
    val opened = ArrayList<LinkTarget>()
    val view = TerminalViewState(terminal, cells, onCommand = {}, onOpenLink = { opened += it }).also { it.resize(100, 108) }
    view.press(MouseButton.LEFT, 30f, 30f, KeyMods.ALT, 1)
    assertEquals(emptyList(), opened)
    assertEquals(listOf("selectPress"), terminal.calls)
  }

  @Test
  fun onlyOptionAloneOpensALink() {
    val opened = ArrayList<LinkTarget>()
    val view = TerminalViewState(terminal, cells, onCommand = {}, onOpenLink = { opened += it }).also { it.resize(100, 108) }
    terminal.link = LinkTarget("https://example.com", confirm = false)
    view.press(MouseButton.LEFT, 30f, 30f, 0, 1)
    view.release(MouseButton.LEFT, 30f, 30f, 0)
    view.press(MouseButton.LEFT, 30f, 30f, KeyMods.ALT or KeyMods.SHIFT, 2)
    view.release(MouseButton.LEFT, 30f, 30f, KeyMods.ALT or KeyMods.SHIFT)
    view.press(MouseButton.RIGHT, 30f, 30f, KeyMods.ALT, 3)
    assertEquals(emptyList(), opened)
    assertEquals(emptyList(), terminal.linksAsked)
  }

  @Test
  fun theImeRectangleFollowsTheCursorOfTheLastFrame() {
    terminal.cursor = 3 to 2
    state.readFrame { _, _ -> }
    assertEquals(cells.cellRect(3, 2), state.imeCursor())
  }

  @Test
  fun detachingCommitsTheComposingTextOnceToItsOwnTerminal() {
    state.composition.compose("あ")
    state.detach()
    state.composition.finish()
    state.composition.compose("い")
    state.composition.commit("い")
    assertEquals(listOf("あ"), terminal.inputs)
  }

  @Test
  fun detachingEndsADragInProgress() {
    terminal.autoscroll = Autoscroll.DOWN
    state.pointer.press(MouseButton.LEFT, GridPoint(1, 1, 8.0, 17.0), 0, 1)
    state.detach()
    assertFalse(state.pointer.needsAutoscroll)
    assertEquals(listOf("selectPress", "selectRelease"), terminal.calls)
  }

  @Test
  fun compositionChangesAreReported() {
    var changes = 0
    val watched = TerminalViewState(terminal, cells, onCommand = {}, onCompositionChanged = { changes++ })
    watched.composition.compose("に")
    watched.composition.commit("日")
    assertEquals(2, changes)
  }

  @Test
  fun aPressOnTheScrollbarScrollsInsteadOfSelecting() {
    withScrollback()
    state.press(MouseButton.LEFT, 96f, 66.5f, 0, 1)
    state.move(96f, 70f, 0)
    state.release(MouseButton.LEFT, 96f, 70f, 0)
    assertEquals(listOf(10L, 11L), terminal.scrolledTo)
    assertEquals(emptyList(), terminal.calls)
  }

  @Test
  fun aThumbDragThatLeavesTheStripKeepsScrolling() {
    withScrollback()
    state.press(MouseButton.LEFT, 96f, 10f, 0, 1)
    state.move(20f, 40f, 0)
    state.release(MouseButton.LEFT, 20f, 40f, 0)
    assertEquals(listOf(6L), terminal.scrolledTo)
    assertEquals(emptyList(), terminal.calls)
  }

  @Test
  fun aSelectionDragThatCrossesTheStripKeepsSelecting() {
    withScrollback()
    state.press(MouseButton.LEFT, 20f, 20f, 0, 1)
    state.move(96f, 20f, 0)
    state.release(MouseButton.LEFT, 96f, 20f, 0)
    assertEquals(listOf("selectPress", "selectDrag", "selectRelease"), terminal.calls)
    assertEquals(emptyList(), terminal.scrolledTo)
  }

  @Test
  fun withoutScrollbackTheStripSelectsLikeTheRestOfTheView() {
    state.press(MouseButton.LEFT, 96f, 20f, 0, 1)
    state.release(MouseButton.LEFT, 96f, 20f, 0)
    assertEquals(listOf("selectPress", "selectRelease"), terminal.calls)
  }

  @Test
  fun hoveringTheStripRedrawsTheView() {
    var changes = 0
    val watched = TerminalViewState(terminal, cells, onCommand = {}, scrollbar = bar, onScrollbarChanged = { changes++ }).also { it.resize(100, 108) }
    terminal.scrollbar = Scrollbar(total = 20, offset = 15, length = 5)
    watched.readFrame { _, _ -> }
    watched.move(96f, 50f, 0)
    watched.move(50f, 50f, 0, crossingEdge = true)
    assertEquals(2, changes)
  }

  @Test
  fun leavingThroughTheRightEdgeHidesTheThumb() {
    terminal.scrollbar = Scrollbar(total = 20, offset = 15, length = 5)
    state.readFrame { _, _ -> }
    state.move(96f, 50f, 0)
    state.exit(100f, 50f, 0)
    assertEquals(null, state.scrollbar.thumb())
  }

  @Test
  fun anotherButtonPressedDuringAThumbDragDoesNotReachTheProgram() {
    terminal.isMouseTracking = true
    withScrollback()
    state.press(MouseButton.LEFT, 96f, 10f, 0, 1)
    state.press(MouseButton.RIGHT, 50f, 40f, 0, 2)
    state.release(MouseButton.RIGHT, 50f, 40f, 0)
    state.release(MouseButton.LEFT, 96f, 10f, 0)
    state.press(MouseButton.LEFT, 20f, 20f, 0, 3)
    assertEquals(listOf("mouse PRESS LEFT"), terminal.calls)
  }
}
