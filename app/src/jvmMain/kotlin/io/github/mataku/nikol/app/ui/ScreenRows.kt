package io.github.mataku.nikol.app.ui

import io.github.mataku.nikol.ui.core.opaque
import io.github.mataku.nikol.terminal.runtime.engine.Frame
import io.github.mataku.nikol.terminal.runtime.engine.RowData
import io.github.mataku.nikol.terminal.runtime.engine.StyleFlags
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Font
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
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

  /** A line under or through cells [from] to [to], exclusive; neighbouring cells of one colour share one. */
  class Stroke(val from: Int, var to: Int, val color: Int, val strikethrough: Boolean)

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
  private val drawnImages = HashMap<Int, Image>()

  /** The images by id, kept until the terminal places them no more; one that has not arrived yet is missing. */
  val images: Map<Int, Image> get() = drawnImages

  fun update(read: (onRow: (Int, RowData) -> Unit) -> Frame): Int {
    val changed = ArrayList<Pair<Int, RowData>>()
    val next = read { y, row -> changed += y to row }
    if (next.rows != rows.size) {
      rows.drop(next.rows).forEach { it?.close() }
      rows = rows.copyOf(next.rows)
    }
    for ((y, row) in changed) {
      if (y >= rows.size) continue
      rows[y]?.close()
      rows[y] = build(row, next)
    }
    updateImages(next)
    frame = next
    return changed.size
  }

  private fun updateImages(next: Frame) {
    for (pixels in next.pixels) {
      val image = Image.makeRaster(ImageInfo(pixels.width, pixels.height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL), pixels.rgba, pixels.width * 4)
      drawnImages.put(pixels.image, image)?.close()
    }
    if (drawnImages.isEmpty()) return
    val placed = next.images.mapTo(HashSet()) { it.image }
    drawnImages.keys.filter { it !in placed }.forEach { drawnImages.remove(it)?.close() }
  }

  override fun close() {
    rows.forEach { it?.close() }
    rows = emptyArray()
    drawnImages.values.forEach { it.close() }
    drawnImages.clear()
    frame = null
  }

  // Primitive arrays rather than lists: a list boxes each glyph and position, several objects per cell on every row the frame rebuilds.
  private class Run(val font: Font, val color: Int) {
    var glyphs = ShortArray(INITIAL_RUN)
    var positions = FloatArray(INITIAL_RUN)
    var count = 0

    fun add(glyph: Short, position: Float) {
      if (count == glyphs.size) {
        glyphs = glyphs.copyOf(count * 2)
        positions = positions.copyOf(count * 2)
      }
      glyphs[count] = glyph
      positions[count] = position
      count++
    }
  }

  private fun build(row: RowData, frame: Frame): DrawnRow {
    val fills = ArrayList<DrawnRow.Fill>()
    val runs = LinkedHashMap<Pair<Font, Int>, Run>()
    val clusters = ArrayList<DrawnRow.Cluster>()
    val strokes = ArrayList<DrawnRow.Stroke>()
    // The run of the cell before, so that the map of runs is asked only where the font or the colour changes.
    var last: Run? = null
    var underline: DrawnRow.Stroke? = null
    var strikethrough: DrawnRow.Stroke? = null
    val hasClusters = row.graphemes.isNotEmpty()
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
      if (flags and StyleFlags.UNDERLINE_MASK != 0) underline = addStroke(strokes, underline, x, color, strikethrough = false)
      if (flags and StyleFlags.STRIKETHROUGH != 0) strikethrough = addStroke(strokes, strikethrough, x, color, strikethrough = true)
      val codepoint = row.codepoints[x]
      if (codepoint == 0 || codepoint == ' '.code) continue
      val (font, glyph) = glyphs.resolve(codepoint, flags and StyleFlags.BOLD != 0)
      val cluster = if (hasClusters) row.graphemes[x] else null
      if (cluster != null) {
        clusters += DrawnRow.Cluster(TextLine.make(cluster, font), x, color)
        continue
      }
      val run = last?.takeIf { it.font === font && it.color == color } ?: runs.getOrPut(font to color) { Run(font, color) }
      run.add(glyph, x * glyphs.cellWidth)
      last = run
    }
    val texts = runs.values.mapNotNull { run ->
      TextBlobBuilder()
        .appendRunPosH(run.font, run.glyphs.copyOf(run.count), run.positions.copyOf(run.count), glyphs.ascent)
        .build()
        ?.let { it to run.color }
    }
    return DrawnRow(fills, texts, clusters, strokes, row.wide)
  }

  /** Extends [last] when it ends at [x] in [color], and otherwise adds a new stroke; returns the stroke that holds [x]. */
  private fun addStroke(strokes: ArrayList<DrawnRow.Stroke>, last: DrawnRow.Stroke?, x: Int, color: Int, strikethrough: Boolean): DrawnRow.Stroke {
    if (last != null && last.to == x && last.color == color) {
      last.to = x + 1
      return last
    }
    return DrawnRow.Stroke(x, x + 1, color, strikethrough).also { strokes += it }
  }

  private fun addFill(fills: ArrayList<DrawnRow.Fill>, x: Int, color: Int) {
    val last = fills.lastOrNull()
    if (last != null && last.to == x && last.color == color) last.to = x + 1 else fills += DrawnRow.Fill(x, x + 1, color)
  }

  private companion object {
    const val INITIAL_RUN = 16
  }
}
