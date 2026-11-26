package io.github.mataku.nikol.vt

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

data class Frame(
  val cols: Int,
  val rows: Int,
  val cursorX: Int,
  val cursorY: Int,
  val cursorVisible: Boolean,
  val foreground: Int,
  val background: Int,
)
