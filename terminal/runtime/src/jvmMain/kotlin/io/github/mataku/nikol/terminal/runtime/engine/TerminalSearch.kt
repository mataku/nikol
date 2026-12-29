package io.github.mataku.nikol.terminal.runtime.engine

import io.github.mataku.nikol.terminal.runtime.vt.Vt
import io.github.mataku.nikol.platform.ffi.checkOk
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.foreign.ValueLayout.JAVA_SHORT

/**
 * One libghostty-vt search over [terminal]. Calls must not overlap, and all but [tick] and [count] must also be serialized with every other use of the terminal.
 */
internal class TerminalSearch(private val terminal: MemorySegment) : AutoCloseable {
  private val arena = Arena.ofShared()
  private val out = arena.allocate(8, 8)
  private val statusOut = arena.allocate(4, 4)
  private val coordinate = arena.allocate(8, 4)
  private val selection = arena.allocate(SELECTION_SIZE, 8)
  private val buffer = arena.allocate(BUFFER_SIZE, 8)
  private var entries: MemorySegment = MemorySegment.NULL
  private var capacity = 0L
  private val handle: MemorySegment

  init {
    val result = Vt.searchNew.invoke(MemorySegment.NULL, out, terminal) as Int
    if (result != 0) arena.close()
    checkOk(result, "search_new")
    handle = out.get(ADDRESS, 0)
  }

  fun needle(query: String) = Arena.ofConfined().use { scope ->
    val bytes = query.toByteArray()
    val text = scope.allocate(Vt.string)
    text.set(ADDRESS, 0, scope.allocateFrom(JAVA_BYTE, *bytes))
    text.set(JAVA_LONG, 8, bytes.size.toLong())
    checkOk(Vt.searchSet.invoke(handle, Vt.SEARCH_OPT_NEEDLE, text) as Int, "search_needle")
  }

  fun feed() = checkOk(Vt.searchFeed.invoke(handle) as Int, "search_feed")

  /** False when there is no match to select. */
  fun step(older: Boolean): Boolean {
    val result = (if (older) Vt.searchSelectNext else Vt.searchSelectPrev).invoke(handle) as Int
    if (result == Vt.RESULT_NO_VALUE) return false
    checkOk(result, "search_select")
    return true
  }

  /** Ticks until the search needs a feed, has caught up, [budgetNanos] has passed, or [yieldNow] is true; returns the status. */
  fun tick(budgetNanos: Long, yieldNow: () -> Boolean = { false }): Int {
    val start = System.nanoTime()
    while (true) {
      checkOk(Vt.searchTick.invoke(handle, statusOut) as Int, "search_tick")
      val status = statusOut.get(JAVA_INT, 0)
      if (status != Vt.SEARCH_RUNNING || System.nanoTime() - start >= budgetNanos || yieldNow()) return status
    }
  }

  fun count(): FindCount {
    checkOk(Vt.searchGet.invoke(handle, Vt.SEARCH_DATA_STATUS, statusOut) as Int, "search_status")
    val status = statusOut.get(JAVA_INT, 0)
    checkOk(Vt.searchGet.invoke(handle, Vt.SEARCH_DATA_TOTAL_MATCHES, out) as Int, "search_total")
    val total = out.get(JAVA_LONG, 0).toInt()
    val result = Vt.searchGet.invoke(handle, Vt.SEARCH_DATA_SELECTED_INDEX, out) as Int
    val selected = if (result == Vt.RESULT_NO_VALUE) null else out.get(JAVA_LONG, 0).toInt().also { checkOk(result, "search_selected_index") }
    return FindCount(total, selected, searching = status == Vt.SEARCH_RUNNING || status == Vt.SEARCH_FEED_REQUIRED)
  }

  /** Reads the matches as of the last feed; the terminal must not change between that feed and this call. */
  fun found(rows: Int, cols: Int): Found {
    val matches = visibleMatches(viewportMatches(), rows, cols)
    val result = Vt.searchGet.invoke(handle, Vt.SEARCH_DATA_SELECTED_MATCH, selection) as Int
    val selected = if (result == Vt.RESULT_NO_VALUE) null else range(selection.also { checkOk(result, "search_selected_match") }, rows, cols)
    return Found(count(), matches, selected)
  }

  override fun close() {
    Vt.searchFree.invoke(handle)
    arena.close()
  }

  // The list runs from newest to oldest, so after the matches on screen the first one off it is above the viewport, and so is every later one.
  // Matches cannot overlap, so no more than one per cell can be on screen.
  private fun visibleMatches(count: Int, rows: Int, cols: Int): List<FoundRange> {
    val matches = ArrayList<FoundRange>()
    for (i in 0 until count) {
      val match = range(entries.asSlice(i * SELECTION_SIZE, SELECTION_SIZE), rows, cols)
      if (match == null) {
        if (matches.isNotEmpty()) break
      } else {
        matches += match
        if (matches.size >= rows * cols) break
      }
    }
    return matches
  }

  private fun viewportMatches(): Int {
    var result = readViewportMatches()
    if (result == Vt.RESULT_OUT_OF_SPACE) {
      capacity = maxOf(buffer.get(JAVA_LONG, 16), capacity * 2)
      entries = arena.allocate(capacity * SELECTION_SIZE, 8)
      result = readViewportMatches()
    }
    checkOk(result, "search_viewport_matches")
    return buffer.get(JAVA_LONG, 16).toInt()
  }

  private fun readViewportMatches(): Int {
    buffer.set(ADDRESS, 0, entries)
    buffer.set(JAVA_LONG, 8, capacity)
    buffer.set(JAVA_LONG, 16, 0L)
    return Vt.searchGet.invoke(handle, Vt.SEARCH_DATA_VIEWPORT_MATCHES, buffer) as Int
  }

  // The viewport list holds whole pages, so an end may lie outside the viewport; a match cut by an edge is kept with that end moved to the edge.
  private fun range(selection: MemorySegment, rows: Int, cols: Int): FoundRange? {
    val start = cell(selection.asSlice(0, GRID_REF_SIZE), rows)
    val end = cell(selection.asSlice(GRID_REF_SIZE, GRID_REF_SIZE), rows)
    return when {
      start != null && end != null -> FoundRange(start, end)
      end != null -> FoundRange(GridCell(0, 0), end)
      start != null -> FoundRange(start, GridCell(cols - 1, rows - 1))
      else -> null
    }
  }

  private fun cell(ref: MemorySegment, rows: Int): GridCell? {
    val result = Vt.pointFromGridRef.invoke(terminal, ref, Vt.POINT_VIEWPORT, coordinate) as Int
    if (result == Vt.RESULT_NO_VALUE) return null
    checkOk(result, "point_from_grid_ref")
    val row = coordinate.get(JAVA_INT, 4)
    return if (row >= rows) null else GridCell(coordinate.get(JAVA_SHORT, 0).toInt() and 0xFFFF, row)
  }

  private companion object {
    const val SELECTION_SIZE = 40L
    const val GRID_REF_SIZE = 16L
    const val BUFFER_SIZE = 24L
  }
}
