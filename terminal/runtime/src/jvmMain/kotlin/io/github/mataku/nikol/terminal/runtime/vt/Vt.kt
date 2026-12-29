package io.github.mataku.nikol.terminal.runtime.vt

import io.github.mataku.nikol.platform.ffi.function
import io.github.mataku.nikol.platform.ffi.linker
import io.github.mataku.nikol.platform.file.nativeFile
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BOOLEAN
import java.lang.foreign.ValueLayout.JAVA_FLOAT
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.foreign.ValueLayout.JAVA_SHORT

/** The name scripts/build-native.sh gives libghostty-vt on the system Nikol runs on; Linux has it for the tests. */
// Not moved to the platform code: it names a file nikol ships, not something of the OS.
@Suppress("PlatformApi")
private val ghosttyLibrary = if (System.getProperty("os.name").orEmpty().startsWith("Mac")) "libghostty-vt.1.dylib" else "libghostty-vt.so.1"

internal object Vt {
  // Not moved to the platform code: the library is libghostty-vt, which nikol ships, not the OS's.
  @Suppress("PlatformApi")
  private val library = SymbolLookup.libraryLookup(nativeFile(ghosttyLibrary).toPath(), Arena.global())

  @JvmField val string: MemoryLayout = MemoryLayout.structLayout(ADDRESS, JAVA_LONG)
  @JvmField val scrollViewport: MemoryLayout = MemoryLayout.structLayout(JAVA_INT, MemoryLayout.paddingLayout(4), JAVA_LONG, JAVA_LONG)

  // Same shape as scrollViewport: a tag and a 16-byte union whose coordinate arm is a u16 x at 8 and a u32 y at 12.
  @JvmField val point: MemoryLayout = MemoryLayout.structLayout(JAVA_INT, MemoryLayout.paddingLayout(4), JAVA_LONG, JAVA_LONG)

  @JvmField val terminalNew = library.function("ghostty_terminal_new", JAVA_INT, ADDRESS, ADDRESS, JAVA_SHORT, JAVA_SHORT)
  @JvmField val terminalFree = library.function("ghostty_terminal_free", null, ADDRESS)
  @JvmField val snapshotEncodeAlloc = library.function("ghostty_snapshot_encode_alloc", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS)
  @JvmField val snapshotDecoderNewBuf = library.function("ghostty_snapshot_decoder_new_buf", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, JAVA_LONG)
  @JvmField val snapshotDecoderSet = library.function("ghostty_snapshot_decoder_set", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val snapshotDecoderDecode = library.function("ghostty_snapshot_decoder_decode", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val snapshotDecoderFree = library.function("ghostty_snapshot_decoder_free", null, ADDRESS)
  @JvmField val free = library.function("ghostty_free", null, ADDRESS, ADDRESS, JAVA_LONG)
  private val versionFunction = library.function("ghostty_version", ADDRESS)
  val version: String by lazy { (versionFunction.invoke() as MemorySegment).reinterpret(Long.MAX_VALUE).getString(0) }
  @JvmField val terminalSet = library.function("ghostty_terminal_set", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val terminalGet = library.function("ghostty_terminal_get", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val terminalResize = library.function("ghostty_terminal_resize", JAVA_INT, ADDRESS, JAVA_SHORT, JAVA_SHORT, JAVA_INT, JAVA_INT)
  @JvmField val colorSchemeReportEncode = library.function("ghostty_color_scheme_report_encode", JAVA_INT, JAVA_INT, ADDRESS, JAVA_LONG, ADDRESS)
  @JvmField val terminalScrollViewport = library.function("ghostty_terminal_scroll_viewport", JAVA_INT, ADDRESS, scrollViewport)
  @JvmField val terminalGridRef = library.function("ghostty_terminal_grid_ref", JAVA_INT, ADDRESS, point, ADDRESS)
  @JvmField val gridRefCell = library.function("ghostty_grid_ref_cell", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val gridRefRow = library.function("ghostty_grid_ref_row", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val gridRefGraphemes = library.function("ghostty_grid_ref_graphemes", JAVA_INT, ADDRESS, ADDRESS, JAVA_LONG, ADDRESS)
  @JvmField val gridRefStyle = library.function("ghostty_grid_ref_style", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val gridRefHyperlinkUri = library.function("ghostty_grid_ref_hyperlink_uri", JAVA_INT, ADDRESS, ADDRESS, JAVA_LONG, ADDRESS)
  @JvmField val cellGet = library.function("ghostty_cell_get", JAVA_INT, JAVA_LONG, JAVA_INT, ADDRESS)
  @JvmField val rowGetData = library.function("ghostty_row_get", JAVA_INT, JAVA_LONG, JAVA_INT, ADDRESS)
  @JvmField val pointFromGridRef = library.function("ghostty_terminal_point_from_grid_ref", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val searchNew = library.function("ghostty_search_new", JAVA_INT, ADDRESS, ADDRESS, ADDRESS)
  @JvmField val searchFree = library.function("ghostty_search_free", null, ADDRESS)
  @JvmField val searchTick = library.function("ghostty_search_tick", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val searchFeed = library.function("ghostty_search_feed", JAVA_INT, ADDRESS)
  @JvmField val searchSelectNext = library.function("ghostty_search_select_next", JAVA_INT, ADDRESS)
  @JvmField val searchSelectPrev = library.function("ghostty_search_select_prev", JAVA_INT, ADDRESS)
  @JvmField val searchSet = library.function("ghostty_search_set", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val searchGet = library.function("ghostty_search_get", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val gestureNew = library.function("ghostty_selection_gesture_new", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val gestureFree = library.function("ghostty_selection_gesture_free", null, ADDRESS, ADDRESS)
  @JvmField val gestureReset = library.function("ghostty_selection_gesture_reset", null, ADDRESS, ADDRESS)
  @JvmField val gestureGet = library.function("ghostty_selection_gesture_get", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val gestureEvent = library.function("ghostty_selection_gesture_event", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS)
  @JvmField val gestureEventNew = library.function("ghostty_selection_gesture_event_new", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT)
  @JvmField val gestureEventFree = library.function("ghostty_selection_gesture_event_free", null, ADDRESS)
  @JvmField val gestureEventSet = library.function("ghostty_selection_gesture_event_set", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val formatterNew = library.function("ghostty_formatter_terminal_new", JAVA_INT, ADDRESS, ADDRESS, ADDRESS)
  @JvmField val formatterSet = library.function("ghostty_formatter_set", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val formatterFormatAlloc = library.function("ghostty_formatter_format_alloc", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS)
  @JvmField val formatterFree = library.function("ghostty_formatter_free", null, ADDRESS)
  @JvmField val mousePosition: MemoryLayout = MemoryLayout.structLayout(JAVA_FLOAT, JAVA_FLOAT)
  @JvmField val mouseEncoderNew = library.function("ghostty_mouse_encoder_new", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val mouseEncoderFree = library.function("ghostty_mouse_encoder_free", null, ADDRESS)
  @JvmField val mouseEncoderSet = library.function("ghostty_mouse_encoder_set", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val mouseEncoderSetFromTerminal = library.function("ghostty_mouse_encoder_set_from_terminal", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val mouseEncoderEncode = library.function("ghostty_mouse_encoder_encode", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, JAVA_LONG, ADDRESS)
  @JvmField val mouseEventNew = library.function("ghostty_mouse_event_new", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val mouseEventFree = library.function("ghostty_mouse_event_free", null, ADDRESS)
  @JvmField val mouseEventSetAction = library.function("ghostty_mouse_event_set_action", JAVA_INT, ADDRESS, JAVA_INT)
  @JvmField val mouseEventSetButton = library.function("ghostty_mouse_event_set_button", JAVA_INT, ADDRESS, JAVA_INT)
  @JvmField val mouseEventClearButton = library.function("ghostty_mouse_event_clear_button", JAVA_INT, ADDRESS)
  @JvmField val mouseEventSetMods = library.function("ghostty_mouse_event_set_mods", JAVA_INT, ADDRESS, JAVA_SHORT)
  @JvmField val mouseEventSetPosition = library.function("ghostty_mouse_event_set_position", JAVA_INT, ADDRESS, mousePosition)
  @JvmField val writer: MemoryLayout = MemoryLayout.structLayout(ADDRESS, ADDRESS)
  @JvmField val terminalPaste = library.function("ghostty_terminal_paste", JAVA_INT, ADDRESS, ADDRESS, ADDRESS)

  /** Calls a GhosttyWriterFn through its pointer, which comes first. */
  @JvmField val callWriter = linker.downcallHandle(FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS, JAVA_LONG))
  @JvmField val terminalWrite = library.function("ghostty_terminal_vt_write", null, ADDRESS, ADDRESS, JAVA_LONG)
  @JvmField val stateNew = library.function("ghostty_render_state_new", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val stateFree = library.function("ghostty_render_state_free", null, ADDRESS)
  @JvmField val beginUpdate = library.function("ghostty_render_state_begin_update", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val endUpdate = library.function("ghostty_render_state_end_update", JAVA_INT, ADDRESS)
  @JvmField val stateClean = library.function("ghostty_render_state_clean", JAVA_INT, ADDRESS)
  @JvmField val stateGet = library.function("ghostty_render_state_get", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val rowIteratorNew = library.function("ghostty_render_state_row_iterator_new", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val rowIteratorFree = library.function("ghostty_render_state_row_iterator_free", null, ADDRESS)
  @JvmField val rowNext = library.function("ghostty_render_state_row_iterator_next", JAVA_BOOLEAN, ADDRESS)
  @JvmField val rowNextDirty = library.function("ghostty_render_state_row_iterator_next_dirty", JAVA_BOOLEAN, ADDRESS, ADDRESS)
  @JvmField val rowGet = library.function("ghostty_render_state_row_get", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val cellsNew = library.function("ghostty_render_state_row_cells_new", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val cellsFree = library.function("ghostty_render_state_row_cells_free", null, ADDRESS)
  @JvmField val cellsSelect = library.function("ghostty_render_state_row_cells_select", JAVA_INT, ADDRESS, JAVA_SHORT)
  @JvmField val cellsGet = library.function("ghostty_render_state_row_cells_get", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val encoderNew = library.function("ghostty_key_encoder_new", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val encoderFree = library.function("ghostty_key_encoder_free", null, ADDRESS)
  @JvmField val encoderSetFromTerminal = library.function("ghostty_key_encoder_set_from_terminal", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val encoderEncode = library.function("ghostty_key_encoder_encode", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, JAVA_LONG, ADDRESS)
  @JvmField val eventNew = library.function("ghostty_key_event_new", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val eventFree = library.function("ghostty_key_event_free", null, ADDRESS)
  @JvmField val eventSetAction = library.function("ghostty_key_event_set_action", JAVA_INT, ADDRESS, JAVA_INT)
  @JvmField val eventSetKey = library.function("ghostty_key_event_set_key", JAVA_INT, ADDRESS, JAVA_INT)
  @JvmField val eventSetMods = library.function("ghostty_key_event_set_mods", JAVA_INT, ADDRESS, JAVA_SHORT)
  @JvmField val eventSetConsumedMods = library.function("ghostty_key_event_set_consumed_mods", JAVA_INT, ADDRESS, JAVA_SHORT)
  @JvmField val eventSetUtf8 = library.function("ghostty_key_event_set_utf8", JAVA_INT, ADDRESS, string)
  @JvmField val eventSetUnshifted = library.function("ghostty_key_event_set_unshifted_codepoint", JAVA_INT, ADDRESS, JAVA_INT)
  @JvmField val typeJson = library.function("ghostty_type_json", ADDRESS)
  @JvmField val imageIteratorNew = library.function("ghostty_render_state_image_iterator_new", JAVA_INT, ADDRESS, ADDRESS)
  @JvmField val imageIteratorFree = library.function("ghostty_render_state_image_iterator_free", null, ADDRESS)
  @JvmField val imageIteratorNext = library.function("ghostty_render_state_image_iterator_next", JAVA_BOOLEAN, ADDRESS)
  @JvmField val imageGetMulti = library.function("ghostty_render_state_image_get_multi", JAVA_INT, ADDRESS, JAVA_LONG, ADDRESS, ADDRESS, ADDRESS)
  @JvmField val kittyImage = library.function("ghostty_kitty_graphics_image", ADDRESS, ADDRESS, JAVA_INT)
  @JvmField val kittyImageGet = library.function("ghostty_kitty_graphics_image_get", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)

  const val OPT_WRITE_PTY = 2
  const val OPT_TITLE_CHANGED = 6
  const val OPT_SIZE = 7
  const val OPT_COLOR_SCHEME = 8
  const val OPT_FOREGROUND = 12
  const val OPT_BACKGROUND = 13
  const val OPT_CURSOR = 14
  const val OPT_PALETTE = 15
  const val OPT_SCROLLBACK_MAX_BYTES = 28
  const val OPT_KITTY_IMAGE_STORAGE_LIMIT = 16
  const val OPT_MODE_DEFAULT = 34
  const val OPT_CONTINUATION_MAX_BYTES = 32
  const val SNAPSHOT_DECODER_OPT_COMPRESS_HISTORY = 3
  const val SNAPSHOT_DECODER_OPT_KITTY_IMAGE_STORAGE_LIMIT = 4
  const val OPT_PROGRAM_STATUS = 47
  const val OPT_PWD_CHANGED = 26
  const val OPT_SEMANTIC_PROMPT = 43
  const val SEMANTIC_PROMPT_START = 1
  const val OPT_SELECTION = 22
  const val DATA_ACTIVE_SCREEN = 6
  const val DATA_MOUSE_TRACKING = 11
  const val DATA_TITLE = 12
  const val DATA_PWD = 13
  const val DATA_MODE = 37
  const val SCREEN_ALTERNATE = 1
  const val MODE_ALTERNATE_SCROLL = 1007
  const val MODE_SYNCHRONIZED_OUTPUT = 2026
  const val MODE_REPORT_COLOR_SCHEME = 2031
  const val COLOR_SCHEME_LIGHT = 0
  const val COLOR_SCHEME_DARK = 1
  const val MOUSE_ENCODER_OPT_SIZE = 3
  const val MOUSE_ENCODER_OPT_ANY_BUTTON_PRESSED = 4
  const val MOUSE_ENCODER_OPT_TRACK_LAST_CELL = 5
  const val DATA_SELECTION = 31
  const val DATA_VIEWPORT_ACTIVE = 32
  const val SCROLL_BOTTOM = 1
  const val SCROLL_DELTA = 2
  const val SCROLL_ROW = 3
  const val DATA_SCROLLBAR = 9
  const val STATE_COLS = 1
  const val STATE_ROWS = 2
  const val STATE_ROW_ITERATOR = 4
  const val STATE_CURSOR = 18
  const val STATE_COLORS = 19
  const val STATE_IMAGE_ITERATOR = 22
  const val STATE_IMAGE_PLACEMENTS_GENERATION = 23
  const val DATA_KITTY_IMAGE_MEDIUM_FILE = 27
  const val DATA_KITTY_IMAGE_MEDIUM_TEMP_FILE = 28
  const val DATA_KITTY_IMAGE_MEDIUM_SHARED_MEM = 29
  const val DATA_KITTY_GRAPHICS = 30
  const val IMAGE_PROTOCOL_KITTY = 0
  const val KITTY_IMAGE_WIDTH = 3
  const val KITTY_IMAGE_HEIGHT = 4
  const val KITTY_IMAGE_FORMAT = 5
  const val KITTY_IMAGE_PIXELS = 7
  const val KITTY_IMAGE_GENERATION = 9
  const val KITTY_FORMAT_RGB = 0
  const val KITTY_FORMAT_RGBA = 1
  const val KITTY_FORMAT_GRAY_ALPHA = 3
  const val KITTY_FORMAT_GRAY = 4
  const val RESULT_SUCCESS = 0
  const val ROW_CELLS = 3
  const val ROW_SELECTION = 4
  const val ROW_CELLS_RAW = 5
  const val CELL_STYLE = 2
  const val CELL_GRAPHEMES_UTF8 = 9
  const val POINT_VIEWPORT = 1
  const val CELL_DATA_WIDE = 3
  const val CELL_DATA_HAS_HYPERLINK = 7
  const val CELL_WIDE_SPACER_TAIL = 2
  const val CELL_WIDE_SPACER_HEAD = 3
  const val ROW_DATA_WRAP = 1
  const val ROW_DATA_WRAP_CONTINUATION = 2
  const val GESTURE_PRESS = 0
  const val GESTURE_RELEASE = 1
  const val GESTURE_DRAG = 2
  const val GESTURE_AUTOSCROLL_TICK = 3
  const val GESTURE_OPT_REF = 1
  const val GESTURE_OPT_POSITION = 2
  const val GESTURE_OPT_TIME_NS = 4
  const val GESTURE_OPT_REPEAT_INTERVAL_NS = 5
  const val GESTURE_OPT_GEOMETRY = 9
  const val GESTURE_OPT_VIEWPORT = 10
  const val GESTURE_DATA_AUTOSCROLL = 3
  const val FORMATTER_OPT_EMIT = 1
  const val FORMATTER_OPT_UNWRAP = 2
  const val FORMATTER_OPT_TRIM = 3
  const val FORMATTER_OPT_SELECTION = 4
  const val FORMAT_PLAIN = 0
  const val RESULT_OUT_OF_SPACE = -3
  const val RESULT_NO_VALUE = -4
  const val SEARCH_RUNNING = 0
  const val SEARCH_FEED_REQUIRED = 1
  const val SEARCH_OPT_NEEDLE = 1
  const val SEARCH_DATA_STATUS = 1
  const val SEARCH_DATA_TOTAL_MATCHES = 3
  const val SEARCH_DATA_SELECTED_INDEX = 4
  const val SEARCH_DATA_SELECTED_MATCH = 5
  const val SEARCH_DATA_VIEWPORT_MATCHES = 7
  const val RESULT_REJECTED = -7

  fun typeJson(): String = (typeJson.invoke() as MemorySegment).reinterpret(1 shl 20).getString(0)
}
