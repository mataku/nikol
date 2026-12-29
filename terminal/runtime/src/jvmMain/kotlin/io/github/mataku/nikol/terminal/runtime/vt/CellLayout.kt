package io.github.mataku.nikol.terminal.runtime.vt

/** The bits of a raw GhosttyCell in libghostty-vt 1.0.2. They are not ABI, so [verify] must pass before decoding. */
internal object CellLayout {
  private val expected = listOf(
    "\"content_tag\":{\"lsb\":0,\"width\":2",
    "\"content\":{\"lsb\":2,\"width\":24",
    "\"style_id\":{\"lsb\":26,\"width\":16",
    "\"wide\":{\"lsb\":42,\"width\":2",
  )

  private val verified by lazy {
    val json = Vt.typeJson().replace(Regex("\\s"), "")
    val cell = json.substringAfter("\"GhosttyCell\":").take(1600)
    for (field in expected) check(field in cell) { "GhosttyCell layout changed, missing $field" }
  }

  fun verify() = verified

  const val TAG_CODEPOINT = 0
  const val TAG_GRAPHEME = 1
  const val TAG_BG_PALETTE = 2
  const val TAG_BG_RGB = 3

  fun tag(cell: Long) = (cell and 3).toInt()

  fun content(cell: Long) = ((cell ushr 2) and 0xFFFFFF).toInt()

  fun style(cell: Long) = ((cell ushr 26) and 0xFFFF).toInt()

  fun wide(cell: Long) = ((cell ushr 42) and 3).toByte()
}
