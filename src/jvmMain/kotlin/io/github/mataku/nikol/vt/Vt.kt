package io.github.mataku.nikol.vt

import io.github.mataku.nikol.ffi.function
import io.github.mataku.nikol.ffi.nativeFile
import java.lang.foreign.Arena
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BOOLEAN
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.foreign.ValueLayout.JAVA_SHORT

internal object Vt {
  private val library = SymbolLookup.libraryLookup(nativeFile("libghostty-vt.1.dylib").toPath(), Arena.global())

  @JvmField val string: MemoryLayout = MemoryLayout.structLayout(ADDRESS, JAVA_LONG)

  @JvmField val terminalNew = library.function("ghostty_terminal_new", JAVA_INT, ADDRESS, ADDRESS, JAVA_SHORT, JAVA_SHORT)
  @JvmField val terminalFree = library.function("ghostty_terminal_free", null, ADDRESS)
  @JvmField val terminalSet = library.function("ghostty_terminal_set", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val terminalGet = library.function("ghostty_terminal_get", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
  @JvmField val terminalResize = library.function("ghostty_terminal_resize", JAVA_INT, ADDRESS, JAVA_SHORT, JAVA_SHORT, JAVA_INT, JAVA_INT)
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

  const val OPT_WRITE_PTY = 2
  const val OPT_TITLE_CHANGED = 6
  const val OPT_FOREGROUND = 12
  const val OPT_BACKGROUND = 13
  const val OPT_CURSOR = 14
  const val OPT_PALETTE = 15
  const val OPT_SCROLLBACK_MAX_BYTES = 28
  const val OPT_MODE_DEFAULT = 34
  const val OPT_PROGRAM_STATUS = 47
  const val DATA_TITLE = 12
  const val STATE_COLS = 1
  const val STATE_ROWS = 2
  const val STATE_ROW_ITERATOR = 4
  const val STATE_CURSOR = 18
  const val STATE_COLORS = 19
  const val ROW_CELLS = 3
  const val ROW_CELLS_RAW = 5
  const val CELL_STYLE = 2
  const val CELL_GRAPHEMES_UTF8 = 9
  const val MODE_GRAPHEME_CLUSTER = 2027

  fun typeJson(): String = (typeJson.invoke() as MemorySegment).reinterpret(1 shl 20).getString(0)
}
