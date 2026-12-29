package io.github.mataku.nikol.app.view

import io.github.mataku.nikol.app.input.KeyMap
import io.github.mataku.nikol.app.input.KeyRouter
import io.github.mataku.nikol.terminal.runtime.engine.LinkTarget
import io.github.mataku.nikol.app.input.PointerRouter
import io.github.mataku.nikol.app.state.Command
import io.github.mataku.nikol.terminal.runtime.engine.Frame
import io.github.mataku.nikol.terminal.runtime.engine.KeyAction
import io.github.mataku.nikol.terminal.runtime.engine.KeyMods
import io.github.mataku.nikol.terminal.runtime.engine.MouseButton
import io.github.mataku.nikol.terminal.runtime.engine.RowData
import io.github.mataku.nikol.app.webview.WebViewPlatform
import kotlinx.coroutines.channels.ReceiveChannel

class TerminalViewState(
  private val terminal: ViewedTerminal,
  val cells: CellMetrics,
  onCommand: (Command) -> Unit,
  onKeySent: () -> Unit = {},
  onCompositionChanged: () -> Unit = {},
  keyMap: () -> KeyMap = { KeyMap.DEFAULT },
  scrollbar: ScrollbarMetrics = ScrollbarMetrics(0f, 0f, 0f, 0f, 0f),
  onScrollbarChanged: () -> Unit = {},
  private val onFocusPane: () -> Unit = {},
  private val onOpenLink: (LinkTarget) -> Unit = {},
  private val onTyped: () -> Unit = {},
) {
  private var attached = true
  private var readEveryRow = true
  private var cursorX = 0
  private var cursorY = 0
  private var focusingClick = false

  /** Whether this view is the focused pane of its tab; a press on one that is not only asks for the focus. */
  var focusedPane = true

  val keys = KeyRouter(onCommand, keyMap, WebViewPlatform::handedByPage) {
    onKeySent()
    // A release belongs to a press already counted, and can arrive after the press itself opened another workspace.
    if (terminal.key(it) && it.action != KeyAction.RELEASE) onTyped()
  }
  val pointer = PointerRouter(terminal) { onCommand(Command.SelectionFinished) }
  val composition = Composition(onCompositionChanged) {
    if (attached) {
      terminal.input(it.toByteArray())
      onTyped()
    }
  }
  val scrollbar = ScrollbarControl(scrollbar, scrollTo = { if (attached) terminal.scrollToRow(it) }, onChanged = onScrollbarChanged)

  val changed: ReceiveChannel<Unit> get() = terminal.changed

  fun readFrame(onRow: (y: Int, row: RowData) -> Unit): Frame {
    val frame = terminal.readFrame(readEveryRow, onRow)
    readEveryRow = false
    cursorX = frame.cursorX
    cursorY = frame.cursorY
    scrollbar.update(frame.scrollbar)
    return frame
  }

  fun resize(widthPx: Int, heightPx: Int) {
    scrollbar.resize(widthPx, heightPx)
    val size = cells.gridFor(widthPx, heightPx)
    terminal.resize(size, cells.width.toInt(), cells.height.toInt())
  }

  // The click that picks a pane is not the program's: on Claude Code it could choose an option the user never read.
  fun press(button: MouseButton?, x: Float, y: Float, mods: Int, timeNanos: Long) {
    if (!focusedPane || focusingClick) {
      focusingClick = true
      onFocusPane()
      return
    }
    if (scrollbar.dragging) return
    if (button == MouseButton.LEFT && !pointer.busy && scrollbar.owns(x, y)) {
      scrollbar.press(y)
    } else if (button == MouseButton.LEFT && mods == KeyMods.ALT && !pointer.busy) {
      val at = cells.pointAt(x, y)
      terminal.linkAt(at)?.let(onOpenLink) ?: pointer.press(button, at, mods, timeNanos)
    } else {
      pointer.press(button, cells.pointAt(x, y), mods, timeNanos)
    }
  }

  fun move(x: Float, y: Float, mods: Int, crossingEdge: Boolean = false) {
    if (focusingClick) return
    scrollbar.hover(x, y)
    if (scrollbar.dragging) scrollbar.drag(y) else pointer.move(cells.pointAt(x, y), mods, crossingEdge)
  }

  fun exit(x: Float, y: Float, mods: Int) {
    scrollbar.leave()
    if (scrollbar.dragging) scrollbar.drag(y) else pointer.move(cells.pointAt(x, y), mods, crossingEdge = true)
  }

  fun release(button: MouseButton?, x: Float, y: Float, mods: Int) {
    if (focusingClick) {
      focusingClick = false
      return
    }
    if (scrollbar.dragging) {
      if (button == MouseButton.LEFT) scrollbar.release()
    } else {
      pointer.release(button, cells.pointAt(x, y), mods)
    }
  }

  fun imeCursor(): CellRect = cells.cellRect(cursorX, cursorY)

  fun focusLost() = keys.reset()

  fun detach() {
    composition.finish()
    attached = false
    pointer.cancel()
    scrollbar.release()
    keys.reset()
  }
}
