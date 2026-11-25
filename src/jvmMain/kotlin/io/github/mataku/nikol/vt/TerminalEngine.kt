package io.github.mataku.nikol.vt

import io.github.mataku.nikol.ffi.checkOk
import io.github.mataku.nikol.ffi.linker
import io.github.mataku.nikol.terminal.GridSize
import io.github.mataku.nikol.terminal.ProgramStatus
import io.github.mataku.nikol.terminal.Theme
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BOOLEAN
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.foreign.ValueLayout.JAVA_SHORT
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

private const val FEED_BUFFER = 65536
private const val SCROLLBACK_BYTES = 10_000_000L
private const val KEY_BUFFER = 256L
private const val GRAPHEME_BUFFER = 1024L

class TerminalEngine(size: GridSize, theme: Theme, private val events: Events) : AutoCloseable {
  /** Called on the thread that called [feed], after the terminal lock is released. */
  interface Events {
    fun onReply(bytes: ByteArray)

    fun onStatus(status: ProgramStatus)

    fun onTitle(title: String)
  }

  private val arena = Arena.ofShared()

  // Fair, because the reader takes this lock thousands of times per second and would otherwise starve the view.
  private val lock = ReentrantLock(true)

  // Taken before lock. Keeps close() from freeing the render state under a running readFrame.
  private val frameLock = ReentrantLock()

  private val feedBuffer = arena.allocate(FEED_BUFFER.toLong())
  private val out = arena.allocate(16, 8)
  private val styleOut = arena.allocate(16, 8)
  private val viewOut = arena.allocate(16, 8)
  private val colorsOut = arena.allocate(COLORS_SIZE, 8)
  private val cursorOut = arena.allocate(CURSOR_SIZE, 8)
  private val graphemeBytes = arena.allocate(GRAPHEME_BUFFER)
  private val graphemeOut = arena.allocate(24, 8)
  private val keyBytes = arena.allocate(KEY_BUFFER)
  private val keyLength = arena.allocate(JAVA_LONG)
  private val titleOut = arena.allocate(Vt.string)

  private val terminal: MemorySegment
  private val state: MemorySegment
  private val rowIterator: MemorySegment
  private val cells: MemorySegment
  private val encoder: MemorySegment
  private val keyEvent: MemorySegment
  private val iteratorRef = arena.allocate(ADDRESS)
  private val cellsRef = arena.allocate(ADDRESS)

  // Filled by callbacks under the lock, delivered by feed and resize after they release it.
  private var queued = ArrayList<() -> Unit>()
  private val palette = IntArray(256)
  private var closed = false

  internal val isLockedByCurrentThread: Boolean get() = lock.isHeldByCurrentThread

  init {
    CellLayout.verify()
    checkOk(Vt.terminalNew.invoke(MemorySegment.NULL, out, size.cols.toShort(), size.rows.toShort()) as Int, "terminal_new")
    terminal = out.get(ADDRESS, 0)
    set(Vt.OPT_SCROLLBACK_MAX_BYTES, arena.allocateFrom(JAVA_LONG, SCROLLBACK_BYTES))
    val mode = arena.allocate(4, 2)
    mode.set(JAVA_SHORT, 0, Vt.MODE_GRAPHEME_CLUSTER.toShort())
    mode.set(JAVA_BOOLEAN, 2, true)
    set(Vt.OPT_MODE_DEFAULT, mode)
    setColors(Vt.OPT_FOREGROUND, theme.foreground)
    setColors(Vt.OPT_BACKGROUND, theme.background)
    setColors(Vt.OPT_CURSOR, theme.cursor)
    setColors(Vt.OPT_PALETTE, *theme.palette())
    set(Vt.OPT_WRITE_PTY, upcall("onWritePty", ADDRESS, ADDRESS, ADDRESS, JAVA_LONG))
    set(Vt.OPT_TITLE_CHANGED, upcall("onTitleChanged", ADDRESS, ADDRESS))
    // Without this callback libghostty-vt does not answer OSC 7501 queries, and programs treat it as unsupported.
    set(Vt.OPT_PROGRAM_STATUS, upcall("onProgramStatus", ADDRESS, ADDRESS, ADDRESS))
    checkOk(Vt.stateNew.invoke(MemorySegment.NULL, out) as Int, "render_state_new")
    state = out.get(ADDRESS, 0)
    checkOk(Vt.rowIteratorNew.invoke(MemorySegment.NULL, out) as Int, "row_iterator_new")
    rowIterator = out.get(ADDRESS, 0)
    checkOk(Vt.cellsNew.invoke(MemorySegment.NULL, out) as Int, "row_cells_new")
    cells = out.get(ADDRESS, 0)
    checkOk(Vt.encoderNew.invoke(MemorySegment.NULL, out) as Int, "key_encoder_new")
    encoder = out.get(ADDRESS, 0)
    checkOk(Vt.eventNew.invoke(MemorySegment.NULL, out) as Int, "key_event_new")
    keyEvent = out.get(ADDRESS, 0)
    iteratorRef.set(ADDRESS, 0, rowIterator)
    cellsRef.set(ADDRESS, 0, cells)
  }

  fun feed(buffer: ByteArray, length: Int) = locked {
    var offset = 0
    while (offset < length) {
      val count = minOf(length - offset, FEED_BUFFER)
      MemorySegment.copy(buffer, offset, feedBuffer, JAVA_BYTE, 0, count)
      Vt.terminalWrite.invoke(terminal, feedBuffer, count.toLong())
      offset += count
    }
  }

  fun resize(size: GridSize, cellWidth: Int, cellHeight: Int) = locked {
    checkOk(
      Vt.terminalResize.invoke(terminal, size.cols.toShort(), size.rows.toShort(), cellWidth, cellHeight) as Int,
      "terminal_resize",
    )
  }

  fun encode(input: KeyInput): ByteArray = lock.withLock {
    if (closed) return ByteArray(0)
    Arena.ofConfined().use { scope ->
      val bytes = input.text.toByteArray()
      val text = scope.allocate(Vt.string)
      if (bytes.isNotEmpty()) text.set(ADDRESS, 0, scope.allocateFrom(JAVA_BYTE, *bytes))
      text.set(JAVA_LONG, 8, bytes.size.toLong())
      checkOk(Vt.encoderSetFromTerminal.invoke(encoder, terminal) as Int, "encoder_set_from_terminal")
      checkOk(Vt.eventSetAction.invoke(keyEvent, input.action.ordinal) as Int, "event_set_action")
      checkOk(Vt.eventSetKey.invoke(keyEvent, input.key) as Int, "event_set_key")
      checkOk(Vt.eventSetMods.invoke(keyEvent, input.mods.toShort()) as Int, "event_set_mods")
      checkOk(Vt.eventSetConsumedMods.invoke(keyEvent, input.consumedMods.toShort()) as Int, "event_set_consumed_mods")
      checkOk(Vt.eventSetUnshifted.invoke(keyEvent, input.unshifted) as Int, "event_set_unshifted")
      checkOk(Vt.eventSetUtf8.invoke(keyEvent, text) as Int, "event_set_utf8")
      checkOk(Vt.encoderEncode.invoke(encoder, keyEvent, keyBytes, KEY_BUFFER, keyLength) as Int, "encode")
      // The event keeps the pointer, and the text dies with this scope.
      text.set(JAVA_LONG, 8, 0L)
      checkOk(Vt.eventSetUtf8.invoke(keyEvent, text) as Int, "event_clear_utf8")
    }
    keyBytes.asSlice(0, keyLength.get(JAVA_LONG, 0)).toArray(JAVA_BYTE)
  }

  /** Reading consumes the change flags, so a view that did not see every earlier frame must pass [all]. */
  fun readFrame(all: Boolean, onRow: (y: Int, row: RowData) -> Unit): Frame = frameLock.withLock {
    val begun = lock.withLock {
      if (!closed) checkOk(Vt.beginUpdate.invoke(state, terminal) as Int, "begin_update")
      !closed
    }
    if (!begun) return Frame(0, 0, 0, 0, false, 0, 0)
    checkOk(Vt.endUpdate.invoke(state) as Int, "end_update")
    readColors()
    checkOk(Vt.stateGet.invoke(state, Vt.STATE_ROW_ITERATOR, iteratorRef) as Int, "row_iterator")
    var next = 0
    while (if (all) Vt.rowNext.invoke(rowIterator) as Boolean else Vt.rowNextDirty.invoke(rowIterator, out) as Boolean) {
      val y = if (all) next++ else out.get(JAVA_SHORT, 0).toInt() and 0xFFFF
      onRow(y, readRow())
    }
    checkOk(Vt.stateClean.invoke(state) as Int, "clean")
    readFrameInfo()
  }

  override fun close() = frameLock.withLock {
    lock.withLock {
      if (closed) return
      closed = true
      Vt.eventFree.invoke(keyEvent)
      Vt.encoderFree.invoke(encoder)
      Vt.cellsFree.invoke(cells)
      Vt.rowIteratorFree.invoke(rowIterator)
      Vt.stateFree.invoke(state)
      Vt.terminalFree.invoke(terminal)
      arena.close()
    }
  }

  @Suppress("unused", "UNUSED_PARAMETER")
  fun onWritePty(terminal: MemorySegment, userdata: MemorySegment, data: MemorySegment, length: Long) {
    val bytes = data.reinterpret(length).toArray(JAVA_BYTE)
    queued += { events.onReply(bytes) }
  }

  @Suppress("unused", "UNUSED_PARAMETER")
  fun onTitleChanged(terminal: MemorySegment, userdata: MemorySegment) {
    checkOk(Vt.terminalGet.invoke(this.terminal, Vt.DATA_TITLE, titleOut) as Int, "title")
    val title = string(titleOut, 0)
    queued += { events.onTitle(title) }
  }

  @Suppress("unused", "UNUSED_PARAMETER")
  fun onProgramStatus(terminal: MemorySegment, userdata: MemorySegment, pointer: MemorySegment) {
    val report = pointer.reinterpret(STATUS_SIZE)
    val status = ProgramStatus(
      state = ProgramStatus.State.entries.getOrNull(report.get(JAVA_INT, 0)) ?: return,
      kind = ProgramStatus.Kind.entries.getOrNull(report.get(JAVA_INT, 4)) ?: ProgramStatus.Kind.NONE,
      progress = report.get(JAVA_BYTE, 8).toInt().takeIf { it >= 0 },
      id = string(report, 16),
      app = string(report, 32),
      title = string(report, 48),
      message = string(report, 64),
    )
    queued += { events.onStatus(status) }
  }

  private fun locked(action: () -> Unit) {
    val delivery = lock.withLock {
      if (closed) return
      action()
      if (queued.isEmpty()) return
      queued.also { queued = ArrayList() }
    }
    delivery.forEach { it() }
  }

  private fun set(option: Int, value: MemorySegment) =
    checkOk(Vt.terminalSet.invoke(terminal, option, value) as Int, "terminal_set $option")

  private fun setColors(option: Int, vararg colors: Int) {
    val segment = arena.allocate(colors.size * 3L)
    colors.forEachIndexed { i, rgb ->
      segment.set(JAVA_BYTE, i * 3L, (rgb shr 16).toByte())
      segment.set(JAVA_BYTE, i * 3L + 1, (rgb shr 8).toByte())
      segment.set(JAVA_BYTE, i * 3L + 2, rgb.toByte())
    }
    set(option, segment)
  }

  private fun upcall(method: String, vararg layouts: MemoryLayout): MemorySegment {
    val types = layouts.map { if (it == JAVA_LONG) Long::class.javaPrimitiveType!! else MemorySegment::class.java }
    val target = MethodHandles.lookup().bind(this, method, MethodType.methodType(Void.TYPE, types))
    return linker.upcallStub(target, FunctionDescriptor.ofVoid(*layouts), arena)
  }

  private fun readRow(): RowData {
    checkOk(Vt.rowGet.invoke(rowIterator, Vt.ROW_CELLS_RAW, viewOut) as Int, "row_cells_raw")
    checkOk(Vt.rowGet.invoke(rowIterator, Vt.ROW_CELLS, cellsRef) as Int, "row_cells")
    val length = viewOut.get(JAVA_LONG, 8)
    val raw = viewOut.get(ADDRESS, 0).reinterpret(length * 8)
    val row = RowData(length.toInt())
    var lastStyle = 0
    var fg = RowData.NO_COLOR
    var bg = RowData.NO_COLOR
    var flags = 0
    for (x in 0 until row.cols) {
      val cell = raw.getAtIndex(JAVA_LONG, x.toLong())
      val style = CellLayout.style(cell)
      if (style != lastStyle) {
        lastStyle = style
        if (style == 0) {
          fg = RowData.NO_COLOR
          bg = RowData.NO_COLOR
          flags = 0
        } else {
          checkOk(Vt.cellsSelect.invoke(cells, x.toShort()) as Int, "select")
          checkOk(Vt.cellsGet.invoke(cells, Vt.CELL_STYLE, styleOut) as Int, "style")
          fg = styleColor(0)
          bg = styleColor(4)
          flags = styleOut.get(JAVA_SHORT, 12).toInt() and 0xFFFF
        }
      }
      row.wide[x] = CellLayout.wide(cell)
      row.fg[x] = fg
      row.bg[x] = bg
      row.flags[x] = flags
      val content = CellLayout.content(cell)
      when (CellLayout.tag(cell)) {
        CellLayout.TAG_CODEPOINT -> row.codepoints[x] = content and 0x1FFFFF

        CellLayout.TAG_GRAPHEME -> {
          row.codepoints[x] = content and 0x1FFFFF
          row.graphemes[x] = readGrapheme(x)
        }

        CellLayout.TAG_BG_PALETTE -> row.bg[x] = palette[content and 0xFF]

        CellLayout.TAG_BG_RGB -> row.bg[x] = ((content and 0xFF) shl 16) or (content and 0xFF00) or (content ushr 16)
      }
    }
    return row
  }

  private fun styleColor(offset: Long): Int = when (styleOut.get(JAVA_BYTE, offset).toInt()) {
    1 -> palette[styleOut.get(JAVA_BYTE, offset + 1).toInt() and 0xFF]
    2 -> rgb(styleOut, offset + 1)
    else -> RowData.NO_COLOR
  }

  private fun readGrapheme(x: Int): String {
    checkOk(Vt.cellsSelect.invoke(cells, x.toShort()) as Int, "select")
    graphemeOut.set(ADDRESS, 0, graphemeBytes)
    graphemeOut.set(JAVA_LONG, 8, GRAPHEME_BUFFER)
    graphemeOut.set(JAVA_LONG, 16, 0L)
    if (Vt.cellsGet.invoke(cells, Vt.CELL_GRAPHEMES_UTF8, graphemeOut) as Int != 0) return "�"
    return String(graphemeBytes.asSlice(0, graphemeOut.get(JAVA_LONG, 16)).toArray(JAVA_BYTE), Charsets.UTF_8)
  }

  private fun readColors() {
    colorsOut.set(JAVA_LONG, 0, COLORS_SIZE)
    checkOk(Vt.stateGet.invoke(state, Vt.STATE_COLORS, colorsOut) as Int, "colors")
    for (i in 0 until 256) palette[i] = rgb(colorsOut, 18L + i * 3)
  }

  private fun readFrameInfo(): Frame {
    cursorOut.set(JAVA_LONG, 0, CURSOR_SIZE)
    checkOk(Vt.stateGet.invoke(state, Vt.STATE_CURSOR, cursorOut) as Int, "cursor")
    val inViewport = cursorOut.get(JAVA_BOOLEAN, 8)
    return Frame(
      cols = stateShort(Vt.STATE_COLS),
      rows = stateShort(Vt.STATE_ROWS),
      cursorX = if (inViewport) cursorOut.get(JAVA_SHORT, 10).toInt() and 0xFFFF else 0,
      cursorY = if (inViewport) cursorOut.get(JAVA_SHORT, 12).toInt() and 0xFFFF else 0,
      cursorVisible = inViewport && cursorOut.get(JAVA_BOOLEAN, 15),
      foreground = rgb(colorsOut, 11),
      background = rgb(colorsOut, 8),
    )
  }

  private fun stateShort(data: Int): Int {
    checkOk(Vt.stateGet.invoke(state, data, out) as Int, "state_get $data")
    return out.get(JAVA_SHORT, 0).toInt() and 0xFFFF
  }

  private fun rgb(segment: MemorySegment, offset: Long): Int =
    ((segment.get(JAVA_BYTE, offset).toInt() and 0xFF) shl 16) or
      ((segment.get(JAVA_BYTE, offset + 1).toInt() and 0xFF) shl 8) or
      (segment.get(JAVA_BYTE, offset + 2).toInt() and 0xFF)

  private fun string(segment: MemorySegment, offset: Long): String {
    val length = segment.get(JAVA_LONG, offset + 8)
    if (length == 0L) return ""
    return String(segment.get(ADDRESS, offset).reinterpret(length).toArray(JAVA_BYTE), Charsets.UTF_8)
  }

  private companion object {
    const val COLORS_SIZE = 792L
    const val CURSOR_SIZE = 24L
    const val STATUS_SIZE = 80L
  }
}
