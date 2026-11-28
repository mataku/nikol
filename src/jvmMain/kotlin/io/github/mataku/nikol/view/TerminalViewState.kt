package io.github.mataku.nikol.view

import io.github.mataku.nikol.input.KeyMap
import io.github.mataku.nikol.input.KeyRouter
import io.github.mataku.nikol.input.PointerRouter
import io.github.mataku.nikol.state.Command
import io.github.mataku.nikol.vt.Frame
import io.github.mataku.nikol.vt.RowData
import kotlinx.coroutines.channels.ReceiveChannel

class TerminalViewState(
  private val terminal: ViewedTerminal,
  val cells: CellMetrics,
  onCommand: (Command) -> Unit,
  onKeySent: () -> Unit = {},
  onCompositionChanged: () -> Unit = {},
  keyMap: () -> KeyMap = { KeyMap.DEFAULT },
) {
  private var attached = true
  private var readEveryRow = true
  private var cursorX = 0
  private var cursorY = 0

  val keys = KeyRouter(onCommand, keyMap) {
    onKeySent()
    terminal.key(it)
  }
  val pointer = PointerRouter(terminal) { onCommand(Command.SelectionFinished) }
  val composition = Composition(onCompositionChanged) { if (attached) terminal.input(it.toByteArray()) }

  val changed: ReceiveChannel<Unit> get() = terminal.changed

  fun readFrame(onRow: (y: Int, row: RowData) -> Unit): Frame {
    val frame = terminal.readFrame(readEveryRow, onRow)
    readEveryRow = false
    cursorX = frame.cursorX
    cursorY = frame.cursorY
    return frame
  }

  fun resize(widthPx: Int, heightPx: Int) =
    terminal.resize(cells.gridFor(widthPx, heightPx), cells.width.toInt(), cells.height.toInt())

  fun imeCursor(): CellRect = cells.cellRect(cursorX, cursorY)

  fun focusLost() = keys.reset()

  fun detach() {
    composition.finish()
    attached = false
    pointer.cancel()
    keys.reset()
  }
}
