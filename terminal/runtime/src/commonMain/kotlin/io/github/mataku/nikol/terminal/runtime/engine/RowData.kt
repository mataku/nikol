package io.github.mataku.nikol.terminal.runtime.engine

object StyleFlags {
  const val BOLD = 1
  const val FAINT = 4
  const val INVERSE = 16
  const val INVISIBLE = 32
  const val STRIKETHROUGH = 64
  const val UNDERLINE_MASK = 0x700
}

class RowData(val cols: Int) {
  val codepoints = IntArray(cols)

  val wide = ByteArray(cols)
  val fg = IntArray(cols)
  val bg = IntArray(cols)
  val flags = IntArray(cols)
  val graphemes = HashMap<Int, String>()

  /** Inclusive; both are -1 when the row has no selected cell. */
  var selectionStart = -1
  var selectionEnd = -1

  fun isSelected(x: Int) = x in selectionStart..selectionEnd

  companion object {
    const val NO_COLOR = -1
  }
}

/** A pointer over the grid: the cell under it, and its position in pixels from the grid's top left corner. */
data class GridPoint(val col: Int, val row: Int, val x: Double, val y: Double)

enum class Autoscroll { NONE, UP, DOWN }

enum class ImageLayer { BELOW_BACKGROUND, BELOW_TEXT, ABOVE_TEXT }

/** Where to draw an image: [col] and [row] are cells of the viewport and may be negative; sizes and offsets are in device pixels, sources in image pixels. */
data class ImagePlacement(
  val image: Int,
  val generation: Long,
  val layer: ImageLayer,
  val z: Int,
  val col: Int,
  val row: Int,
  val offsetX: Int,
  val offsetY: Int,
  val width: Int,
  val height: Int,
  val sourceX: Int,
  val sourceY: Int,
  val sourceWidth: Int,
  val sourceHeight: Int,
)

class ImagePixels(val image: Int, val generation: Long, val width: Int, val height: Int, val rgba: ByteArray)

data class Frame(
  val cols: Int,
  val rows: Int,
  val cursorX: Int,
  val cursorY: Int,
  val cursorVisible: Boolean,
  val foreground: Int,
  val background: Int,
  val images: List<ImagePlacement> = emptyList(),
  val pixels: List<ImagePixels> = emptyList(),
  /** Null while no search is open. */
  val found: Found? = null,
  val scrollbar: Scrollbar = Scrollbar.NONE,
)

/** Rows of the screen and its scrollback: [offset] is the first row the viewport shows, out of [total], and [length] rows show. */
data class Scrollbar(val total: Long, val offset: Long, val length: Long) {
  val hasScrollback: Boolean get() = length > 0 && total > length

  val lastOffset: Long get() = (total - length).coerceAtLeast(0)

  companion object {
    val NONE = Scrollbar(0, 0, 0)
  }
}
