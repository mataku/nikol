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

  companion object {
    const val NO_COLOR = -1
  }
}

data class Frame(
  val cols: Int,
  val rows: Int,
  val cursorX: Int,
  val cursorY: Int,
  val cursorVisible: Boolean,
  val foreground: Int,
  val background: Int,
)
