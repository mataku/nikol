package io.github.mataku.nikol.ui

import io.github.mataku.nikol.vt.Frame
import io.github.mataku.nikol.vt.RowData
import io.github.mataku.nikol.vt.StyleFlags
import org.jetbrains.skia.Font
import org.jetbrains.skia.TextBlob
import org.jetbrains.skia.TextBlobBuilder
import org.jetbrains.skia.TextLine

class DrawnRow(
  val fills: List<Fill>,
  val texts: List<Pair<TextBlob, Int>>,
  val clusters: List<Cluster>,
  val strokes: List<Stroke>,
  private val wide: ByteArray,
) : AutoCloseable {
  class Fill(val from: Int, var to: Int, val color: Int)

  class Cluster(val line: TextLine, val x: Int, val color: Int)

  class Stroke(val x: Int, val color: Int, val strikethrough: Boolean)

  fun cellsAt(x: Int): Int = if (wide.getOrNull(x)?.toInt() == 1) 2 else 1

  override fun close() {
    texts.forEach { it.first.close() }
    clusters.forEach { it.line.close() }
  }
}

class ScreenRows(private val glyphs: Glyphs) : AutoCloseable {
  var rows: Array<DrawnRow?> = emptyArray()
    private set
  var frame: Frame? = null
    private set

  fun update(read: (all: Boolean, onRow: (Int, RowData) -> Unit) -> Frame, all: Boolean): Int {
    val changed = ArrayList<Pair<Int, RowData>>()
    val next = read(all) { y, row -> changed += y to row }
    if (next.rows != rows.size) {
      rows.drop(next.rows).forEach { it?.close() }
      rows = rows.copyOf(next.rows)
    }
    for ((y, row) in changed) {
      if (y >= rows.size) continue
      rows[y]?.close()
      rows[y] = build(row, next)
    }
    frame = next
    return changed.size
  }

  override fun close() {
    rows.forEach { it?.close() }
    rows = emptyArray()
    frame = null
  }

  private class Run(val font: Font, val color: Int) {
    val glyphs = ArrayList<Short>()
    val positions = ArrayList<Float>()
  }

  private fun build(row: RowData, frame: Frame): DrawnRow {
    val fills = ArrayList<DrawnRow.Fill>()
    val runs = LinkedHashMap<Pair<Font, Int>, Run>()
    val clusters = ArrayList<DrawnRow.Cluster>()
    val strokes = ArrayList<DrawnRow.Stroke>()
    for (x in 0 until row.cols) {
      val flags = row.flags[x]
      var fg = if (row.fg[x] == RowData.NO_COLOR) frame.foreground else row.fg[x]
      var bg = row.bg[x]
      if ((flags and StyleFlags.INVERSE != 0) != row.isSelected(x)) {
        val swapped = if (bg == RowData.NO_COLOR) frame.background else bg
        bg = fg
        fg = swapped
      }
      if (bg != RowData.NO_COLOR) addFill(fills, x, opaque(bg))
      if (flags and StyleFlags.INVISIBLE != 0) continue
      val color = if (flags and StyleFlags.FAINT != 0) 0x80000000.toInt() or fg else opaque(fg)
      if (flags and StyleFlags.UNDERLINE_MASK != 0) strokes += DrawnRow.Stroke(x, color, strikethrough = false)
      if (flags and StyleFlags.STRIKETHROUGH != 0) strokes += DrawnRow.Stroke(x, color, strikethrough = true)
      val codepoint = row.codepoints[x]
      if (codepoint == 0 || codepoint == ' '.code) continue
      val (font, glyph) = glyphs.resolve(codepoint, flags and StyleFlags.BOLD != 0)
      val cluster = row.graphemes[x]
      if (cluster != null) {
        clusters += DrawnRow.Cluster(TextLine.make(cluster, font), x, color)
        continue
      }
      val run = runs.getOrPut(font to color) { Run(font, color) }
      run.glyphs += glyph
      run.positions += x * glyphs.cellWidth
    }
    val texts = runs.values.mapNotNull { run ->
      TextBlobBuilder()
        .appendRunPosH(run.font, run.glyphs.toShortArray(), run.positions.toFloatArray(), glyphs.ascent)
        .build()
        ?.let { it to run.color }
    }
    return DrawnRow(fills, texts, clusters, strokes, row.wide)
  }

  private fun addFill(fills: ArrayList<DrawnRow.Fill>, x: Int, color: Int) {
    val last = fills.lastOrNull()
    if (last != null && last.to == x && last.color == color) last.to = x + 1 else fills += DrawnRow.Fill(x, x + 1, color)
  }
}

internal fun opaque(rgb: Int): Int = 0xFF000000.toInt() or rgb
