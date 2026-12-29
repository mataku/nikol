package io.github.mataku.nikol.terminal.runtime.vt

/** Struct layouts copied from the libghostty-vt 1.0.2 headers; [verify] checks them against the library's own type description. */
internal object Layouts {
  private val expected = mapOf(
    "GhosttyTerminalScrollViewport" to listOf(SIZE + "24", field("tag", 0), field("value", 8, 16)),
    "GhosttyTerminalScrollbar" to listOf(SIZE + "24", field("total", 0, 8), field("offset", 8, 8), field("len", 16, 8)),
    "GhosttyPoint" to listOf(SIZE + "24", field("tag", 0), field("value", 8, 16)),
    "GhosttyPointCoordinate" to listOf(SIZE + "8", field("x", 0, 2), field("y", 4, 4)),
    "GhosttyGridRef" to listOf(SIZE + "16"),
    "GhosttySelection" to listOf(SIZE + "40", field("start", 0, 16), field("end", 16, 16), field("rectangle", 32, 1)),
    "GhosttySelectionBuffer" to listOf(SIZE + "24", field("ptr", 0, 8), field("cap", 8, 8), field("len", 16, 8)),
    "GhosttySurfacePosition" to listOf(SIZE + "16", field("x", 0, 8), field("y", 8, 8)),
    "GhosttySelectionGestureGeometry" to listOf(
      SIZE + "16",
      field("columns", 0, 4),
      field("cell_width", 4, 4),
      field("padding_left", 8, 4),
      field("screen_height", 12, 4),
    ),
    "GhosttyPaste" to listOf(
      SIZE + "56",
      field("location", 8, 4),
      field("source", 12, 4),
      field("mimes", 16, 8),
      field("mimes_len", 24, 8),
      field("reader", 32, 16),
      field("allow_unsafe", 48, 1),
    ),
    "GhosttyMimeReader" to listOf(SIZE + "16", field("read", 0, 8), field("userdata", 8, 8)),
    "GhosttyMousePosition" to listOf(SIZE + "8", field("x", 0, 4), field("y", 4, 4)),
    "GhosttyMouseEncoderSize" to listOf(
      SIZE + "40",
      field("screen_width", 8, 4),
      field("screen_height", 12, 4),
      field("cell_width", 16, 4),
      field("cell_height", 20, 4),
      field("padding_top", 24, 4),
      field("padding_bottom", 28, 4),
      field("padding_right", 32, 4),
      field("padding_left", 36, 4),
    ),
    "GhosttyTerminalSemanticPrompt" to listOf(SIZE + "48", field("kind", 0, 4)),
    "GhosttyTerminalModeConfig" to listOf(SIZE + "4", field("mode", 0, 2), field("value", 2, 1)),
    "GhosttyRenderStateRowSelection" to listOf(SIZE + "16", field("size", 0, 8), field("start_x", 8, 2), field("end_x", 10, 2)),
  )

  private val json by lazy { Vt.typeJson().replace(Regex("\\s"), "") }

  private val verified by lazy {
    for ((name, parts) in expected) {
      val type = type(name)
      for (part in parts) check(part in type) { "$name layout changed, missing $part" }
    }
  }

  fun verify() = verified

  private fun type(name: String): String {
    val key = "\"$name\":{"
    val start = json.indexOf(key).also { check(it >= 0) { "$name is not in the type description" } } + key.length - 1
    var depth = 0
    for (i in start until json.length) {
      when (json[i]) {
        '{' -> depth++
        '}' -> if (--depth == 0) return json.substring(start, i + 1)
      }
    }
    error("$name is not closed in the type description")
  }

  private const val SIZE = "\"kind\":\"struct\",\"size\":"

  private fun field(name: String, offset: Int, size: Int? = null) =
    "\"$name\":{\"offset\":$offset" + (size?.let { ",\"size\":$it" } ?: "")
}
