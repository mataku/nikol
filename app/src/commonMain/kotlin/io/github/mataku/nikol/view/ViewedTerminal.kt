package io.github.mataku.nikol.view

import io.github.mataku.nikol.input.LinkTarget
import io.github.mataku.nikol.input.PointerTarget
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.vt.Frame
import io.github.mataku.nikol.vt.GridPoint
import io.github.mataku.nikol.vt.KeyInput
import io.github.mataku.nikol.vt.RowData
import kotlinx.coroutines.channels.ReceiveChannel

interface ViewedTerminal : PointerTarget {
  /** Only one view at a time may receive from it: a second receiver would steal signals. */
  val changed: ReceiveChannel<Unit>

  fun readFrame(all: Boolean, onRow: (y: Int, row: RowData) -> Unit): Frame

  fun key(input: KeyInput): Boolean

  fun input(bytes: ByteArray)

  fun resize(size: GridSize, cellWidth: Int, cellHeight: Int)

  /** [row] counts from the top of the scrollback, as [io.github.mataku.nikol.vt.Scrollbar.offset] does. */
  fun scrollToRow(row: Long)

  fun linkAt(at: GridPoint): LinkTarget?
}
