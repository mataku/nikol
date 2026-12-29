package io.github.mataku.nikol.app.view

import io.github.mataku.nikol.terminal.runtime.engine.LinkTarget
import io.github.mataku.nikol.app.input.PointerTarget
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.engine.Frame
import io.github.mataku.nikol.terminal.runtime.engine.GridPoint
import io.github.mataku.nikol.terminal.runtime.engine.KeyInput
import io.github.mataku.nikol.terminal.runtime.engine.RowData
import kotlinx.coroutines.channels.ReceiveChannel

interface ViewedTerminal : PointerTarget {
  /** Only one view at a time may receive from it: a second receiver would steal signals. */
  val changed: ReceiveChannel<Unit>

  fun readFrame(all: Boolean, onRow: (y: Int, row: RowData) -> Unit): Frame

  fun key(input: KeyInput): Boolean

  fun input(bytes: ByteArray)

  fun resize(size: GridSize, cellWidth: Int, cellHeight: Int)

  /** [row] counts from the top of the scrollback, as [io.github.mataku.nikol.terminal.runtime.engine.Scrollbar.offset] does. */
  fun scrollToRow(row: Long)

  fun linkAt(at: GridPoint): LinkTarget?
}
