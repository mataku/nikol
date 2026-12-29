package io.github.mataku.nikol.terminal.runtime.engine

import io.github.mataku.nikol.terminal.runtime.vt.CellLayout
import io.github.mataku.nikol.terminal.runtime.vt.Layouts
import io.github.mataku.nikol.terminal.runtime.vt.Vt
import io.github.mataku.nikol.platform.ffi.checkOk
import io.github.mataku.nikol.platform.ffi.linker
import io.github.mataku.nikol.terminal.runtime.GridSize
import io.github.mataku.nikol.terminal.runtime.PasteResult
import io.github.mataku.nikol.terminal.runtime.ProgramStatus
import io.github.mataku.nikol.settings.core.terminal.Theme
import io.github.mataku.nikol.terminal.protocol.EngineSettings
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BOOLEAN
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_DOUBLE
import java.lang.foreign.ValueLayout.JAVA_FLOAT
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.foreign.ValueLayout.JAVA_SHORT
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

private const val FEED_BUFFER = 65536
private const val KEY_BUFFER = 256L
private const val GRAPHEME_BUFFER = 1024L
private const val FIND_TICK_NANOS = 250_000L
private const val LINK_GRAPHEME_CODEPOINTS = 16L

class TerminalEngine(private var size: GridSize, theme: Theme, private val events: Events, snapshot: ByteArray? = null) : AutoCloseable {
  /** Called on the thread that called [feed], after the terminal lock is released. */
  interface Events {
    fun onReply(bytes: ByteArray)

    fun onPasted(bytes: ByteArray) = onReply(bytes)

    fun onStatus(status: ProgramStatus)

    fun onTitle(title: String)

    fun onDirectory(reported: String)

    fun onPromptStarted()
  }

  private val arena = Arena.ofShared()

  // Fair, because the reader takes this lock thousands of times per second and would otherwise starve the view.
  private val lock = ReentrantLock(true)

  // Taken before lock. Keeps close() from freeing the render state under a running readFrame.
  private val frameLock = ReentrantLock()

  // Taken after lock when both are needed. Ticking a search does not read the terminal, so it takes only this and leaves the reader free.
  // Fair, or the search thread, which takes it again at once after each tick, could keep a frame waiting through several ticks.
  private val searchLock = ReentrantLock(true)
  private var search: TerminalSearch? = null

  private val feedBuffer = arena.allocate(FEED_BUFFER.toLong())
  private val out = arena.allocate(16, 8)

  // Used only under frameLock, which readFrame holds without lock, so other threads writing out under lock cannot change it mid-read.
  private val frameOut = arena.allocate(16, 8)
  private val snapshotPointer = arena.allocate(ADDRESS)
  private val snapshotLength = arena.allocate(JAVA_LONG)
  private val styleOut = arena.allocate(16, 8)
  private val viewOut = arena.allocate(16, 8)
  private val colorsOut = arena.allocate(COLORS_SIZE, 8)
  private val cursorOut = arena.allocate(CURSOR_SIZE, 8)
  private val graphemeBytes = arena.allocate(GRAPHEME_BUFFER)
  private val graphemeOut = arena.allocate(24, 8)
  private val keyBytes = arena.allocate(KEY_BUFFER)
  private val keyLength = arena.allocate(JAVA_LONG)
  private val titleOut = arena.allocate(Vt.string)
  private val scrollOut = arena.allocate(Vt.scrollViewport)
  private val scrollbarOut = arena.allocate(SCROLLBAR_SIZE, 8)
  private val pointOut = arena.allocate(Vt.point)
  private val refOut = arena.allocate(GRID_REF_SIZE, 8)
  private val selectionOut = arena.allocate(SELECTION_SIZE, 8)
  private val rowSelectionOut = arena.allocate(16, 8)
  private val positionOut = arena.allocate(16, 8)
  private val geometryOut = arena.allocate(16, 4)
  private val coordinateOut = arena.allocate(8, 4)
  private val linkCodepoints = arena.allocate(JAVA_INT, LINK_GRAPHEME_CODEPOINTS)
  private val linkUri = arena.allocate(Links.MAX_URL_LENGTH.toLong())
  private val linkStyle = arena.allocate(STYLE_SIZE, 8)
  private val valueOut = arena.allocate(8, 8)
  private val bufferOut = arena.allocate(ADDRESS)
  private val pastedOut = arena.allocate(JAVA_BOOLEAN)
  private val colorsIn = arena.allocate(256 * 3L)
  private val modeOut = arena.allocate(4, 2)
  private val mouseSizeOut = arena.allocate(MOUSE_SIZE, 8)
  private val mimeReader: MemorySegment = linker.upcallStub(
    MethodHandles.lookup().bind(
      this,
      "onReadMime",
      MethodType.methodType(Boolean::class.javaPrimitiveType, MemorySegment::class.java, MemorySegment::class.java, MemorySegment::class.java),
    ),
    FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, Vt.string, Vt.writer),
    arena,
  )

  private val sizeReporter: MemorySegment = linker.upcallStub(
    MethodHandles.lookup().bind(
      this,
      "onSize",
      MethodType.methodType(Boolean::class.javaPrimitiveType, MemorySegment::class.java, MemorySegment::class.java, MemorySegment::class.java),
    ),
    FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS, ADDRESS),
    arena,
  )

  private val colorSchemeReporter: MemorySegment = linker.upcallStub(
    MethodHandles.lookup().bind(
      this,
      "onColorScheme",
      MethodType.methodType(Boolean::class.javaPrimitiveType, MemorySegment::class.java, MemorySegment::class.java, MemorySegment::class.java),
    ),
    FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS, ADDRESS),
    arena,
  )

  private var dark = theme.isDark
  private val schemeReport = arena.allocate(COLOR_SCHEME_REPORT_BYTES)
  private val schemeReportLength = arena.allocate(JAVA_LONG)

  // Set only for the duration of a ghostty_terminal_paste call, which reads it through onReadMime.
  private var pasteText: ByteArray? = null

  private val terminal: MemorySegment
  private val state: MemorySegment
  private val rowIterator: MemorySegment
  private val cells: MemorySegment
  private val encoder: MemorySegment
  private val keyEvent: MemorySegment
  private val gesture: MemorySegment
  private val mouseEncoder: MemorySegment
  private val mouseEvent: MemorySegment
  private val pressEvent: MemorySegment
  private val releaseEvent: MemorySegment
  private val dragEvent: MemorySegment
  private val autoscrollEvent: MemorySegment
  private var selectionChanged = false
  private var themeChanged = false
  private var cellWidth = 1
  private var cellHeight = 1
  private val iteratorRef = arena.allocate(ADDRESS)
  private val images: KittyImages
  private val cellsRef = arena.allocate(ADDRESS)

  // Filled by callbacks under the lock, delivered by feed and resize after they release it.
  private var queued = ArrayList<() -> Unit>()
  private val palette = IntArray(256)
  private var closed = false

  internal val isLockedByCurrentThread: Boolean get() = lock.isHeldByCurrentThread

  init {
    // What a step creates is freed if a later one throws, since nothing could close an engine that never finished building.
    val undo = ArrayList<() -> Unit>()
    undo += { arena.close() }
    try {
      CellLayout.verify()
      Layouts.verify()
      images = KittyImages(arena).also { undo += { it.close() } }
      terminal = (if (snapshot == null) newTerminal() else restore(snapshot)).also { undo += { Vt.terminalFree.invoke(it) } }
      set(Vt.OPT_SCROLLBACK_MAX_BYTES, arena.allocateFrom(JAVA_LONG, EngineSettings.SCROLLBACK_BYTES))
      set(Vt.OPT_KITTY_IMAGE_STORAGE_LIMIT, arena.allocateFrom(JAVA_LONG, EngineSettings.IMAGE_STORAGE_BYTES))
      setThemeColors(theme)
      set(Vt.OPT_WRITE_PTY, upcall("onWritePty", ADDRESS, ADDRESS, ADDRESS, JAVA_LONG))
      set(Vt.OPT_TITLE_CHANGED, upcall("onTitleChanged", ADDRESS, ADDRESS))
      // Without it libghostty-vt answers neither size queries (CSI 14/16/18 t) nor the report a program waits for when it turns on in-band size reports (mode 2048).
      set(Vt.OPT_SIZE, sizeReporter)
      // Without it libghostty-vt leaves CSI ? 996 n unanswered, and a program that asks cannot pick its colors for the theme's shade.
      set(Vt.OPT_COLOR_SCHEME, colorSchemeReporter)
      set(Vt.OPT_PWD_CHANGED, upcall("onPwdChanged", ADDRESS, ADDRESS))
      set(Vt.OPT_SEMANTIC_PROMPT, upcall("onSemanticPrompt", ADDRESS, ADDRESS, ADDRESS))
      // Without this callback libghostty-vt does not answer OSC 7501 queries, and programs treat it as unsupported.
      set(Vt.OPT_PROGRAM_STATUS, upcall("onProgramStatus", ADDRESS, ADDRESS, ADDRESS))
      state = created(Vt.stateNew, "render_state_new", undo) { Vt.stateFree.invoke(it) }
      rowIterator = created(Vt.rowIteratorNew, "row_iterator_new", undo) { Vt.rowIteratorFree.invoke(it) }
      cells = created(Vt.cellsNew, "row_cells_new", undo) { Vt.cellsFree.invoke(it) }
      encoder = created(Vt.encoderNew, "key_encoder_new", undo) { Vt.encoderFree.invoke(it) }
      keyEvent = created(Vt.eventNew, "key_event_new", undo) { Vt.eventFree.invoke(it) }
      mouseEncoder = created(Vt.mouseEncoderNew, "mouse_encoder_new", undo) { Vt.mouseEncoderFree.invoke(it) }
      mouseEvent = created(Vt.mouseEventNew, "mouse_event_new", undo) { Vt.mouseEventFree.invoke(it) }
      valueOut.set(JAVA_BOOLEAN, 0, true)
      checkOk(Vt.mouseEncoderSet.invoke(mouseEncoder, Vt.MOUSE_ENCODER_OPT_TRACK_LAST_CELL, valueOut) as Int, "mouse_track_last_cell")
      val selecting = terminal
      gesture = created(Vt.gestureNew, "gesture_new", undo) { Vt.gestureFree.invoke(it, selecting) }
      pressEvent = gestureEvent(Vt.GESTURE_PRESS, undo)
      valueOut.set(JAVA_LONG, 0, REPEAT_INTERVAL_NANOS)
      checkOk(Vt.gestureEventSet.invoke(pressEvent, Vt.GESTURE_OPT_REPEAT_INTERVAL_NS, valueOut) as Int, "gesture_interval")
      releaseEvent = gestureEvent(Vt.GESTURE_RELEASE, undo)
      dragEvent = gestureEvent(Vt.GESTURE_DRAG, undo)
      autoscrollEvent = gestureEvent(Vt.GESTURE_AUTOSCROLL_TICK, undo)
      iteratorRef.set(ADDRESS, 0, rowIterator)
      cellsRef.set(ADDRESS, 0, cells)
    } catch (e: Throwable) {
      for (step in undo.asReversed()) {
        try {
          step()
        } catch (failed: Throwable) {
          e.addSuppressed(failed)
        }
      }
      throw e
    }
  }

  private fun created(new: MethodHandle, what: String, undo: MutableList<() -> Unit>, free: (MemorySegment) -> Unit): MemorySegment {
    checkOk(new.invoke(MemorySegment.NULL, out) as Int, what)
    return out.get(ADDRESS, 0).also { undo += { free(it) } }
  }

  private fun newTerminal(): MemorySegment {
    checkOk(Vt.terminalNew.invoke(MemorySegment.NULL, out, size.cols.toShort(), size.rows.toShort()) as Int, "terminal_new")
    val created = out.get(ADDRESS, 0)
    val mode = arena.allocate(4, 2)
    mode.set(JAVA_SHORT, 0, EngineSettings.GRAPHEME_CLUSTER_MODE.toShort())
    mode.set(JAVA_BOOLEAN, 2, true)
    checkOk(Vt.terminalSet.invoke(created, Vt.OPT_MODE_DEFAULT, mode) as Int, "mode_default")
    return created
  }

  // Modes are not set again here: the snapshot carries the program's own, and a default set now would undo one it changed.
  private fun restore(snapshot: ByteArray): MemorySegment = Arena.ofConfined().use { scratch ->
    val bytes = scratch.allocate(snapshot.size.toLong().coerceAtLeast(1))
    MemorySegment.copy(snapshot, 0, bytes, JAVA_BYTE, 0, snapshot.size)
    checkOk(Vt.snapshotDecoderNewBuf.invoke(MemorySegment.NULL, out, bytes, snapshot.size.toLong()) as Int, "snapshot_decoder_new")
    val decoder = out.get(ADDRESS, 0)
    try {
      checkOk(Vt.snapshotDecoderSet.invoke(decoder, Vt.SNAPSHOT_DECODER_OPT_COMPRESS_HISTORY, scratch.allocate(JAVA_BOOLEAN).also { it.set(JAVA_BOOLEAN, 0, true) }) as Int, "compress_history")
      val images = scratch.allocateFrom(JAVA_LONG, EngineSettings.IMAGE_STORAGE_BYTES)
      checkOk(Vt.snapshotDecoderSet.invoke(decoder, Vt.SNAPSHOT_DECODER_OPT_KITTY_IMAGE_STORAGE_LIMIT, images) as Int, "image_limit")
      checkOk(Vt.snapshotDecoderDecode.invoke(decoder, out) as Int, "snapshot_decode")
      out.get(ADDRESS, 0)
    } finally {
      Vt.snapshotDecoderFree.invoke(decoder)
    }
  }

  /** Which Kitty image media other than direct data the terminal accepts: the file medium, the folder the temporary file medium may read ("" when off), and shared memory. */
  internal fun kittyImageMedia(): Triple<Boolean, String, Boolean> = lock.withLock {
    check(!closed) { "the terminal is closed" }
    checkOk(Vt.terminalGet.invoke(terminal, Vt.DATA_KITTY_IMAGE_MEDIUM_FILE, valueOut) as Int, "kitty_image_medium_file")
    val file = valueOut.get(JAVA_BOOLEAN, 0)
    checkOk(Vt.terminalGet.invoke(terminal, Vt.DATA_KITTY_IMAGE_MEDIUM_TEMP_FILE, titleOut) as Int, "kitty_image_medium_temp_file")
    val temporary = string(titleOut, 0)
    checkOk(Vt.terminalGet.invoke(terminal, Vt.DATA_KITTY_IMAGE_MEDIUM_SHARED_MEM, valueOut) as Int, "kitty_image_medium_shared_mem")
    Triple(file, temporary, valueOut.get(JAVA_BOOLEAN, 0))
  }

  /** The title and the reported directory (OSC 7) the terminal holds, which a terminal built from a snapshot has from the start without a change to report. */
  fun titleAndDirectory(): Pair<String, String> = lock.withLock {
    if (closed) return@withLock "" to ""
    checkOk(Vt.terminalGet.invoke(terminal, Vt.DATA_TITLE, titleOut) as Int, "title")
    val title = string(titleOut, 0)
    checkOk(Vt.terminalGet.invoke(terminal, Vt.DATA_PWD, titleOut) as Int, "pwd")
    title to string(titleOut, 0)
  }

  internal fun trackContinuation(maxBytes: Long) = locked {
    valueOut.set(JAVA_LONG, 0, maxBytes)
    set(Vt.OPT_CONTINUATION_MAX_BYTES, valueOut)
  }

  /** Empty once closed. */
  internal fun snapshot(): ByteArray = lock.withLock {
    if (closed) return ByteArray(0)
    checkOk(Vt.snapshotEncodeAlloc.invoke(terminal, MemorySegment.NULL, snapshotPointer, snapshotLength) as Int, "snapshot_encode")
    val size = snapshotLength.get(JAVA_LONG, 0)
    val data = snapshotPointer.get(ADDRESS, 0).reinterpret(size)
    try {
      data.toArray(JAVA_BYTE)
    } finally {
      Vt.free.invoke(MemorySegment.NULL, data, size)
    }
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
    this.size = size
    this.cellWidth = cellWidth.coerceAtLeast(1)
    this.cellHeight = cellHeight.coerceAtLeast(1)
    checkOk(
      Vt.terminalResize.invoke(terminal, size.cols.toShort(), size.rows.toShort(), cellWidth, cellHeight) as Int,
      "terminal_resize",
    )
  }

  /** Negative [rows] scroll up into the scrollback. */
  fun scroll(rows: Int) = locked { scrollViewport(Vt.SCROLL_DELTA, rows.toLong()) }

  fun scrollToBottom() = locked { if (!viewportAtBottom()) scrollViewport(Vt.SCROLL_BOTTOM, 0) }

  /** [row] counts from the top of the scrollback, as [Scrollbar.offset] does. */
  fun scrollToRow(row: Long) = locked { scrollViewport(Vt.SCROLL_ROW, row.coerceAtLeast(0)) }

  val isAtBottom: Boolean get() = lock.withLock { closed || viewportAtBottom() }

  fun paste(text: String, allowUnsafe: Boolean): PasteResult = locked(PasteResult.NOTHING) {
    if (text.isEmpty()) return@locked PasteResult.NOTHING
    Arena.ofConfined().use { scope ->
      val mimeBytes = MIME_TEXT.toByteArray()
      val mime = scope.allocate(Vt.string)
      mime.set(ADDRESS, 0, scope.allocateFrom(JAVA_BYTE, *mimeBytes))
      mime.set(JAVA_LONG, 8, mimeBytes.size.toLong())
      val request = scope.allocate(PASTE_SIZE, 8)
      request.set(JAVA_LONG, 0, PASTE_SIZE)
      request.set(JAVA_INT, 8, CLIPBOARD_STANDARD)
      request.set(JAVA_INT, 12, PASTE_SOURCE_CLIPBOARD)
      request.set(ADDRESS, 16, mime)
      request.set(JAVA_LONG, 24, 1L)
      request.set(ADDRESS, 32, mimeReader)
      request.set(ADDRESS, 40, MemorySegment.NULL)
      request.set(JAVA_BOOLEAN, 48, allowUnsafe)
      pasteText = text.toByteArray()
      val result = try {
        Vt.terminalPaste.invoke(terminal, request, pastedOut) as Int
      } finally {
        pasteText = null
      }
      when (result) {
        0 -> if (pastedOut.get(JAVA_BOOLEAN, 0)) PasteResult.PASTED else PasteResult.NOTHING
        Vt.RESULT_REJECTED -> PasteResult.REJECTED
        else -> error("paste failed: $result")
      }
    }
  }

  /** A null or empty [query] ends the search and frees what it holds. */
  fun find(query: String?): Unit = lock.withLock {
    if (closed) return
    searchLock.withLock {
      if (query.isNullOrEmpty()) {
        search?.close()
        search = null
      } else {
        (search ?: TerminalSearch(terminal).also { search = it }).needle(query)
      }
    }
  }

  /** Selects the next match toward older output, or toward newer when [older] is false, and scrolls to it; false when there is none. */
  fun findStep(older: Boolean): Boolean = lock.withLock {
    if (closed) return false
    searchLock.withLock { search?.step(older) ?: false }
  }

  /** Does a bounded part of the search; null when no search is open. */
  fun advanceFind(): FindCount? {
    val (status, count) = searchLock.withLock {
      val search = search ?: return null
      search.tick(FIND_TICK_NANOS) { searchLock.hasQueuedThreads() } to search.count()
    }
    if (status != Vt.SEARCH_FEED_REQUIRED) return count
    lock.withLock { if (!closed) searchLock.withLock { search?.feed() } }
    return searchLock.withLock { search?.count() }
  }

  val isMouseTracking: Boolean get() = lock.withLock {
    if (closed) return false
    checkOk(Vt.terminalGet.invoke(terminal, Vt.DATA_MOUSE_TRACKING, valueOut) as Int, "mouse_tracking")
    valueOut.get(JAVA_BOOLEAN, 0)
  }

  val isSynchronizedOutput: Boolean get() = lock.withLock {
    if (closed) return false
    modeOut.set(JAVA_SHORT, 0, Vt.MODE_SYNCHRONIZED_OUTPUT.toShort())
    checkOk(Vt.terminalGet.invoke(terminal, Vt.DATA_MODE, modeOut) as Int, "mode")
    modeOut.get(JAVA_BOOLEAN, 2)
  }

  val isAlternateScroll: Boolean get() = lock.withLock {
    if (closed) return false
    checkOk(Vt.terminalGet.invoke(terminal, Vt.DATA_ACTIVE_SCREEN, valueOut) as Int, "active_screen")
    if (valueOut.get(JAVA_INT, 0) != Vt.SCREEN_ALTERNATE) return false
    modeOut.set(JAVA_SHORT, 0, Vt.MODE_ALTERNATE_SCROLL.toShort())
    checkOk(Vt.terminalGet.invoke(terminal, Vt.DATA_MODE, modeOut) as Int, "mode")
    modeOut.get(JAVA_BOOLEAN, 2)
  }

  /** Empty when the program has not asked for this kind of report. A null [button] is motion with no button held. */
  fun encodeMouse(action: MouseAction, button: MouseButton?, mods: Int, at: GridPoint, anyButtonPressed: Boolean): ByteArray = lock.withLock {
    if (closed) return ByteArray(0)
    checkOk(Vt.mouseEncoderSetFromTerminal.invoke(mouseEncoder, terminal) as Int, "mouse_set_from_terminal")
    mouseSizeOut.set(JAVA_LONG, 0, MOUSE_SIZE)
    mouseSizeOut.set(JAVA_INT, 8, size.cols * cellWidth)
    mouseSizeOut.set(JAVA_INT, 12, size.rows * cellHeight)
    mouseSizeOut.set(JAVA_INT, 16, cellWidth)
    mouseSizeOut.set(JAVA_INT, 20, cellHeight)
    for (offset in 24L..36L step 4) mouseSizeOut.set(JAVA_INT, offset, 0)
    checkOk(Vt.mouseEncoderSet.invoke(mouseEncoder, Vt.MOUSE_ENCODER_OPT_SIZE, mouseSizeOut) as Int, "mouse_size")
    valueOut.set(JAVA_BOOLEAN, 0, anyButtonPressed)
    checkOk(Vt.mouseEncoderSet.invoke(mouseEncoder, Vt.MOUSE_ENCODER_OPT_ANY_BUTTON_PRESSED, valueOut) as Int, "mouse_any_button")
    checkOk(Vt.mouseEventSetAction.invoke(mouseEvent, action.ordinal) as Int, "mouse_action")
    if (button == null) {
      checkOk(Vt.mouseEventClearButton.invoke(mouseEvent) as Int, "mouse_clear_button")
    } else {
      checkOk(Vt.mouseEventSetButton.invoke(mouseEvent, button.code) as Int, "mouse_button")
    }
    checkOk(Vt.mouseEventSetMods.invoke(mouseEvent, mods.toShort()) as Int, "mouse_mods")
    positionOut.set(JAVA_FLOAT, 0, at.x.toFloat())
    positionOut.set(JAVA_FLOAT, 4, at.y.toFloat())
    checkOk(Vt.mouseEventSetPosition.invoke(mouseEvent, positionOut.asSlice(0, 8)) as Int, "mouse_position")
    checkOk(Vt.mouseEncoderEncode.invoke(mouseEncoder, mouseEvent, keyBytes, KEY_BUFFER, keyLength) as Int, "mouse_encode")
    keyBytes.asSlice(0, keyLength.get(JAVA_LONG, 0)).toArray(JAVA_BYTE)
  }

  /** [timeNanos] is monotonic; presses close together in time and place become double and triple clicks. */
  fun selectPress(at: GridPoint, timeNanos: Long) = selecting {
    setRef(pressEvent, at)
    setPosition(pressEvent, at)
    valueOut.set(JAVA_LONG, 0, timeNanos)
    checkOk(Vt.gestureEventSet.invoke(pressEvent, Vt.GESTURE_OPT_TIME_NS, valueOut) as Int, "gesture_time")
    applyGesture(pressEvent, clearWithoutResult = true)
  }

  fun selectDrag(at: GridPoint) = selecting {
    setRef(dragEvent, at)
    setPosition(dragEvent, at)
    setGeometry(dragEvent)
    applyGesture(dragEvent, clearWithoutResult = false)
  }

  fun selectRelease(at: GridPoint) = selecting {
    setRef(releaseEvent, at)
    applyGesture(releaseEvent, clearWithoutResult = false)
  }

  fun selectAutoscroll(at: GridPoint) = selecting {
    coordinateOut.set(JAVA_SHORT, 0, at.col.coerceIn(0, size.cols - 1).toShort())
    coordinateOut.set(JAVA_INT, 4, at.row.coerceIn(0, size.rows - 1))
    checkOk(Vt.gestureEventSet.invoke(autoscrollEvent, Vt.GESTURE_OPT_VIEWPORT, coordinateOut) as Int, "gesture_viewport")
    setPosition(autoscrollEvent, at)
    setGeometry(autoscrollEvent)
    applyGesture(autoscrollEvent, clearWithoutResult = false)
  }

  val autoscroll: Autoscroll get() = lock.withLock {
    if (closed) return Autoscroll.NONE
    checkOk(Vt.gestureGet.invoke(gesture, terminal, Vt.GESTURE_DATA_AUTOSCROLL, valueOut) as Int, "gesture_autoscroll")
    Autoscroll.entries.getOrElse(valueOut.get(JAVA_INT, 0)) { Autoscroll.NONE }
  }

  /** The line under [at] as cells, read across the soft-wrapped rows it spans in the viewport, and the index of [at] in it. */
  fun linkCells(at: GridPoint): Pair<List<LinkCell>, Int>? = lock.withLock {
    if (closed || at.col !in 0 until size.cols || at.row !in 0 until size.rows) return null
    var top = at.row
    while (top > 0 && rowFlag(top, Vt.ROW_DATA_WRAP_CONTINUATION)) top--
    var bottom = at.row
    while (bottom < size.rows - 1 && rowFlag(bottom, Vt.ROW_DATA_WRAP)) bottom++
    val cells = ArrayList<LinkCell>((bottom - top + 1) * size.cols)
    for (row in top..bottom) for (col in 0 until size.cols) cells += linkCell(col, row)
    cells to (at.row - top) * size.cols + at.col
  }

  /**
   * What typing does to the view: the selection goes and the newest output shows. True when either changed what is drawn.
   * Under one hold of the lock rather than a call for each step: while a program floods the terminal, every wait for the lock stands behind a whole chunk of its output, which is when a Ctrl+C must not wait three times.
   */
  fun typed(): Boolean = lock.withLock {
    if (closed) return false
    Vt.gestureReset.invoke(gesture, terminal)
    val cleared = hasSelection().also { if (it) setSelection(MemorySegment.NULL) }
    val scrolled = !viewportAtBottom()
    if (scrolled) scrollViewport(Vt.SCROLL_BOTTOM, 0)
    cleared || scrolled
  }

  fun clearSelection(): Boolean = lock.withLock {
    if (closed) return false
    Vt.gestureReset.invoke(gesture, terminal)
    hasSelection().also { if (it) setSelection(MemorySegment.NULL) }
  }

  fun selectedText(): String? = lock.withLock {
    if (closed || !hasSelection()) return null
    checkOk(Vt.formatterNew.invoke(MemorySegment.NULL, out, terminal) as Int, "formatter_new")
    val formatter = out.get(ADDRESS, 0)
    try {
      valueOut.set(JAVA_INT, 0, Vt.FORMAT_PLAIN)
      checkOk(Vt.formatterSet.invoke(formatter, Vt.FORMATTER_OPT_EMIT, valueOut) as Int, "formatter_emit")
      valueOut.set(JAVA_BOOLEAN, 0, true)
      checkOk(Vt.formatterSet.invoke(formatter, Vt.FORMATTER_OPT_UNWRAP, valueOut) as Int, "formatter_unwrap")
      checkOk(Vt.formatterSet.invoke(formatter, Vt.FORMATTER_OPT_TRIM, valueOut) as Int, "formatter_trim")
      checkOk(Vt.formatterSet.invoke(formatter, Vt.FORMATTER_OPT_SELECTION, selectionOut) as Int, "formatter_selection")
      checkOk(Vt.formatterFormatAlloc.invoke(formatter, MemorySegment.NULL, bufferOut, out) as Int, "format")
      val length = out.get(JAVA_LONG, 0)
      val buffer = bufferOut.get(ADDRESS, 0)
      if (length == 0L) return@withLock ""
      String(buffer.reinterpret(length).toArray(JAVA_BYTE), Charsets.UTF_8).also {
        Vt.free.invoke(MemorySegment.NULL, buffer, length)
      }
    } finally {
      Vt.formatterFree.invoke(formatter)
    }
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
    var readAll = all
    var found: Found? = null
    var scrollbar = Scrollbar.NONE
    val begun = lock.withLock {
      if (!closed) checkOk(Vt.beginUpdate.invoke(state, terminal) as Int, "begin_update")
      if (!closed) scrollbar = readScrollbar()
      // Read under the same hold as the rows: the matches are only valid until the terminal next changes.
      if (!closed) found = searchLock.withLock { search?.let { it.feed(); it.found(size.rows, size.cols) } }
      // libghostty-vt does not mark rows dirty when only the selection changes.
      readAll = readAll || selectionChanged || themeChanged
      selectionChanged = false
      themeChanged = false
      !closed
    }
    if (!begun) return Frame(0, 0, 0, 0, false, 0, 0)
    checkOk(Vt.endUpdate.invoke(state) as Int, "end_update")
    readColors()
    checkOk(Vt.stateGet.invoke(state, Vt.STATE_ROW_ITERATOR, iteratorRef) as Int, "row_iterator")
    var next = 0
    while (if (readAll) Vt.rowNext.invoke(rowIterator) as Boolean else Vt.rowNextDirty.invoke(rowIterator, frameOut) as Boolean) {
      val y = if (readAll) next++ else frameOut.get(JAVA_SHORT, 0).toInt() and 0xFFFF
      onRow(y, readRow())
    }
    val placed = images.placements(state)
    // The caller's all, not readAll: a selection or theme change leaves the pixels as they were, and copying every image again would hold the lock for up to the image storage limit.
    val copied = if (placed.isEmpty()) images.pixels(terminal, placed, all) else lock.withLock { if (closed) emptyList() else images.pixels(terminal, placed, all) }
    // Widened after the lock is released: an image of millions of pixels would otherwise hold the output reader for the whole loop.
    val pixels = copied.map { it.toPixels() }
    checkOk(Vt.stateClean.invoke(state) as Int, "clean")
    readFrameInfo().copy(images = placed, pixels = pixels, found = found, scrollbar = scrollbar)
  }

  // Not a new terminal per theme: libghostty-vt keeps the colors a program set (OSC 4, 10 and 11) apart from these defaults, so setting them again keeps those.
  fun setTheme(theme: Theme) {
    val report = lock.withLock {
      if (closed) return
      setThemeColors(theme)
      themeChanged = true
      val changed = dark != theme.isDark
      dark = theme.isDark
      if (changed && mode(Vt.MODE_REPORT_COLOR_SCHEME)) colorSchemeReport() else null
    }
    report?.let(events::onReply)
  }

  // Call with lock held.
  private fun mode(number: Int): Boolean {
    modeOut.set(JAVA_SHORT, 0, number.toShort())
    checkOk(Vt.terminalGet.invoke(terminal, Vt.DATA_MODE, modeOut) as Int, "mode")
    return modeOut.get(JAVA_BOOLEAN, 2)
  }

  // Call with lock held.
  private fun colorSchemeReport(): ByteArray {
    val scheme = if (dark) Vt.COLOR_SCHEME_DARK else Vt.COLOR_SCHEME_LIGHT
    checkOk(Vt.colorSchemeReportEncode.invoke(scheme, schemeReport, COLOR_SCHEME_REPORT_BYTES, schemeReportLength) as Int, "color_scheme_report_encode")
    return schemeReport.asSlice(0, schemeReportLength.get(JAVA_LONG, 0)).toArray(JAVA_BYTE)
  }

  private fun setThemeColors(theme: Theme) {
    setColors(Vt.OPT_FOREGROUND, theme.foreground)
    setColors(Vt.OPT_BACKGROUND, theme.background)
    setColors(Vt.OPT_CURSOR, theme.cursor)
    setColors(Vt.OPT_PALETTE, *theme.palette())
  }

  override fun close(): Unit = frameLock.withLock {
    lock.withLock {
      if (closed) return
      closed = true
      Vt.mouseEventFree.invoke(mouseEvent)
      Vt.mouseEncoderFree.invoke(mouseEncoder)
      Vt.gestureEventFree.invoke(autoscrollEvent)
      Vt.gestureEventFree.invoke(dragEvent)
      Vt.gestureEventFree.invoke(releaseEvent)
      Vt.gestureEventFree.invoke(pressEvent)
      Vt.gestureFree.invoke(gesture, terminal)
      searchLock.withLock {
        search?.close()
        search = null
      }
      Vt.eventFree.invoke(keyEvent)
      Vt.encoderFree.invoke(encoder)
      images.close()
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
    val pasted = pasteText != null
    queued.add { if (pasted) events.onPasted(bytes) else events.onReply(bytes) }
  }

  @Suppress("unused", "UNUSED_PARAMETER")
  fun onReadMime(userdata: MemorySegment, mime: MemorySegment, writer: MemorySegment): Boolean {
    val bytes = pasteText ?: return false
    // An exception thrown out of an upcall ends the JVM, so failures become a false return.
    return runCatching {
      Arena.ofConfined().use { scope ->
        val data = scope.allocateFrom(JAVA_BYTE, *bytes)
        Vt.callWriter.invoke(writer.get(ADDRESS, 0), writer.get(ADDRESS, 8), data, bytes.size.toLong()) as Boolean
      }
    }.getOrDefault(false)
  }

  @Suppress("unused", "UNUSED_PARAMETER")
  fun onSize(terminal: MemorySegment, userdata: MemorySegment, out: MemorySegment): Boolean {
    val report = out.reinterpret(SIZE_REPORT_SIZE)
    report.set(JAVA_SHORT, 0, size.rows.toShort())
    report.set(JAVA_SHORT, 2, size.cols.toShort())
    report.set(JAVA_INT, 4, cellWidth)
    report.set(JAVA_INT, 8, cellHeight)
    return true
  }

  @Suppress("unused", "UNUSED_PARAMETER")
  fun onColorScheme(terminal: MemorySegment, userdata: MemorySegment, out: MemorySegment): Boolean {
    out.reinterpret(Int.SIZE_BYTES.toLong()).set(JAVA_INT, 0, if (dark) Vt.COLOR_SCHEME_DARK else Vt.COLOR_SCHEME_LIGHT)
    return true
  }

  @Suppress("unused", "UNUSED_PARAMETER")
  fun onTitleChanged(terminal: MemorySegment, userdata: MemorySegment) {
    // An exception thrown out of an upcall ends the JVM, so a failed read drops the change.
    if (Vt.terminalGet.invoke(this.terminal, Vt.DATA_TITLE, titleOut) as Int != Vt.RESULT_SUCCESS) return
    val title = string(titleOut, 0)
    queued += { events.onTitle(title) }
  }

  @Suppress("unused", "UNUSED_PARAMETER")
  fun onPwdChanged(terminal: MemorySegment, userdata: MemorySegment) {
    if (Vt.terminalGet.invoke(this.terminal, Vt.DATA_PWD, titleOut) as Int != Vt.RESULT_SUCCESS) return
    val reported = string(titleOut, 0)
    queued += { events.onDirectory(reported) }
  }

  @Suppress("unused", "UNUSED_PARAMETER")
  fun onSemanticPrompt(terminal: MemorySegment, userdata: MemorySegment, event: MemorySegment) {
    if (event.reinterpret(SEMANTIC_PROMPT_SIZE).get(JAVA_INT, 0) == Vt.SEMANTIC_PROMPT_START) queued += { events.onPromptStarted() }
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

  private fun locked(action: () -> Unit) = locked(Unit, action)

  private fun <T> locked(ifClosed: T, action: () -> T): T {
    var result = ifClosed
    val delivery = lock.withLock {
      if (closed) return ifClosed
      result = action()
      if (queued.isEmpty()) return result
      queued.also { queued = ArrayList() }
    }
    delivery.forEach { it() }
    return result
  }

  private fun selecting(action: () -> Unit) = lock.withLock {
    if (!closed) action()
  }

  private fun refAt(col: Int, row: Int) {
    pointOut.set(JAVA_INT, 0, Vt.POINT_VIEWPORT)
    pointOut.set(JAVA_SHORT, 8, col.toShort())
    pointOut.set(JAVA_INT, 12, row)
    checkOk(Vt.terminalGridRef.invoke(terminal, pointOut, refOut) as Int, "grid_ref")
  }

  private fun rowFlag(row: Int, data: Int): Boolean {
    refAt(0, row)
    checkOk(Vt.gridRefRow.invoke(refOut, valueOut) as Int, "grid_ref_row")
    checkOk(Vt.rowGetData.invoke(valueOut.get(JAVA_LONG, 0), data, valueOut) as Int, "row_get")
    return valueOut.get(JAVA_BOOLEAN, 0)
  }

  private fun linkCell(col: Int, row: Int): LinkCell {
    refAt(col, row)
    checkOk(Vt.gridRefCell.invoke(refOut, valueOut) as Int, "grid_ref_cell")
    val cell = valueOut.get(JAVA_LONG, 0)
    checkOk(Vt.cellGet.invoke(cell, Vt.CELL_DATA_WIDE, valueOut) as Int, "cell_wide")
    val wide = valueOut.get(JAVA_INT, 0)
    if (wide == Vt.CELL_WIDE_SPACER_TAIL || wide == Vt.CELL_WIDE_SPACER_HEAD) return LinkCell("")
    checkOk(Vt.gridRefStyle.invoke(refOut, linkStyle) as Int, "grid_ref_style")
    // Hidden text read as a space, so that concealed cells after a shown address cannot lengthen the link it opens without asking.
    if ((linkStyle.get(JAVA_SHORT, STYLE_FLAGS_OFFSET).toInt() and StyleFlags.INVISIBLE) != 0) return LinkCell(" ")
    checkOk(Vt.cellGet.invoke(cell, Vt.CELL_DATA_HAS_HYPERLINK, valueOut) as Int, "cell_has_hyperlink")
    val uri = if (valueOut.get(JAVA_BOOLEAN, 0)) hyperlinkUri() else null
    val result = Vt.gridRefGraphemes.invoke(refOut, linkCodepoints, LINK_GRAPHEME_CODEPOINTS, valueOut) as Int
    if (result == Vt.RESULT_OUT_OF_SPACE) return LinkCell("\uFFFD", uri)
    checkOk(result, "grid_ref_graphemes")
    val count = valueOut.get(JAVA_LONG, 0).toInt()
    if (count == 0) return LinkCell(" ", uri)
    return LinkCell(buildString { for (i in 0 until count) appendCodePoint(linkCodepoints.getAtIndex(JAVA_INT, i.toLong())) }, uri)
  }

  // A link longer than Links accepts reads as an empty address, which opens nothing, rather than as its first part, which would open another page.
  private fun hyperlinkUri(): String {
    val result = Vt.gridRefHyperlinkUri.invoke(refOut, linkUri, Links.MAX_URL_LENGTH.toLong(), valueOut) as Int
    if (result == Vt.RESULT_OUT_OF_SPACE) return ""
    checkOk(result, "grid_ref_hyperlink_uri")
    return String(linkUri.asSlice(0, valueOut.get(JAVA_LONG, 0)).toArray(JAVA_BYTE), Charsets.UTF_8)
  }

  private fun gestureEvent(type: Int, undo: MutableList<() -> Unit>): MemorySegment {
    checkOk(Vt.gestureEventNew.invoke(MemorySegment.NULL, out, type) as Int, "gesture_event_new")
    return out.get(ADDRESS, 0).also { event -> undo += { Vt.gestureEventFree.invoke(event) } }
  }

  private fun setRef(event: MemorySegment, at: GridPoint) {
    refAt(at.col.coerceIn(0, size.cols - 1), at.row.coerceIn(0, size.rows - 1))
    checkOk(Vt.gestureEventSet.invoke(event, Vt.GESTURE_OPT_REF, refOut) as Int, "gesture_ref")
  }

  private fun setPosition(event: MemorySegment, at: GridPoint) {
    positionOut.set(JAVA_DOUBLE, 0, at.x)
    positionOut.set(JAVA_DOUBLE, 8, at.y)
    checkOk(Vt.gestureEventSet.invoke(event, Vt.GESTURE_OPT_POSITION, positionOut) as Int, "gesture_position")
  }

  private fun setGeometry(event: MemorySegment) {
    geometryOut.set(JAVA_INT, 0, size.cols)
    geometryOut.set(JAVA_INT, 4, cellWidth)
    geometryOut.set(JAVA_INT, 8, 0)
    geometryOut.set(JAVA_INT, 12, size.rows * cellHeight)
    checkOk(Vt.gestureEventSet.invoke(event, Vt.GESTURE_OPT_GEOMETRY, geometryOut) as Int, "gesture_geometry")
  }

  private fun applyGesture(event: MemorySegment, clearWithoutResult: Boolean) {
    val result = Vt.gestureEvent.invoke(gesture, terminal, event, selectionOut) as Int
    when {
      result == 0 -> setSelection(selectionOut)
      result == Vt.RESULT_NO_VALUE -> if (clearWithoutResult) setSelection(MemorySegment.NULL)
      else -> checkOk(result, "gesture_event")
    }
  }

  /** Leaves the current selection in [selectionOut]. */
  private fun hasSelection(): Boolean {
    val result = Vt.terminalGet.invoke(terminal, Vt.DATA_SELECTION, selectionOut) as Int
    if (result == Vt.RESULT_NO_VALUE) return false
    checkOk(result, "selection")
    return true
  }

  private fun setSelection(selection: MemorySegment) {
    set(Vt.OPT_SELECTION, selection)
    selectionChanged = true
  }

  private fun scrollViewport(tag: Int, value: Long) {
    scrollOut.set(JAVA_INT, 0, tag)
    scrollOut.set(JAVA_LONG, 8, value)
    checkOk(Vt.terminalScrollViewport.invoke(terminal, scrollOut) as Int, "scroll_viewport")
  }

  private fun readScrollbar(): Scrollbar {
    checkOk(Vt.terminalGet.invoke(terminal, Vt.DATA_SCROLLBAR, scrollbarOut) as Int, "scrollbar")
    return Scrollbar(scrollbarOut.get(JAVA_LONG, 0), scrollbarOut.get(JAVA_LONG, 8), scrollbarOut.get(JAVA_LONG, 16))
  }

  private fun viewportAtBottom(): Boolean {
    checkOk(Vt.terminalGet.invoke(terminal, Vt.DATA_VIEWPORT_ACTIVE, out) as Int, "viewport_active")
    return out.get(JAVA_BOOLEAN, 0)
  }

  private fun set(option: Int, value: MemorySegment) =
    checkOk(Vt.terminalSet.invoke(terminal, option, value) as Int, "terminal_set $option")

  // One buffer for every call rather than one from the arena per call: the arena lives as long as the terminal, and each change of theme would keep another 780 bytes per tab. libghostty-vt copies the colors when they are set, and calls come under the lock.
  private fun setColors(option: Int, vararg colors: Int) {
    val segment = colorsIn.asSlice(0, colors.size * 3L)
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
    rowSelectionOut.set(JAVA_LONG, 0, 16L)
    if (Vt.rowGet.invoke(rowIterator, Vt.ROW_SELECTION, rowSelectionOut) as Int == 0) {
      row.selectionStart = rowSelectionOut.get(JAVA_SHORT, 8).toInt() and 0xFFFF
      row.selectionEnd = rowSelectionOut.get(JAVA_SHORT, 10).toInt() and 0xFFFF
    }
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
    checkOk(Vt.stateGet.invoke(state, data, frameOut) as Int, "state_get $data")
    return frameOut.get(JAVA_SHORT, 0).toInt() and 0xFFFF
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
    const val SCROLLBAR_SIZE = 24L
    const val CURSOR_SIZE = 24L
    const val STATUS_SIZE = 80L
    const val SEMANTIC_PROMPT_SIZE = 48L
    const val GRID_REF_SIZE = 16L
    const val STYLE_SIZE = 16L
    const val STYLE_FLAGS_OFFSET = 12L
    const val PASTE_SIZE = 56L
    const val MOUSE_SIZE = 40L
    const val CLIPBOARD_STANDARD = 0
    const val PASTE_SOURCE_CLIPBOARD = 0
    const val MIME_TEXT = "text/plain;charset=utf-8"
    const val REPEAT_INTERVAL_NANOS = 500_000_000L
    const val SELECTION_SIZE = 40L
    const val SIZE_REPORT_SIZE = 12L
    const val COLOR_SCHEME_REPORT_BYTES = 16L
  }
}
