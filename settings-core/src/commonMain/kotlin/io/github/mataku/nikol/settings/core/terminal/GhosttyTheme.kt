package io.github.mataku.nikol.settings.core.terminal

private const val CHROME_TOWARD_TEXT = 0.06f

data class ParsedTheme(val theme: Theme, val badLines: List<Int>)

fun parseGhosttyTheme(text: String): ParsedTheme {
  val colors = HashMap<String, Int>()
  val palette = HashMap<Int, Int>()
  val badLines = ArrayList<Int>()
  text.lines().forEachIndexed { index, raw ->
    val line = raw.trim()
    if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
    val equals = line.indexOf('=')
    if (equals < 0) {
      badLines += index + 1
      return@forEachIndexed
    }
    val key = line.substring(0, equals).trim()
    val value = line.substring(equals + 1).trim()
    val ok = when (key) {
      "palette" -> parsePaletteEntry(value)?.let { (n, rgb) -> palette[n] = rgb } != null
      in COLOR_KEYS -> parseColor(value)?.let { colors[key] = it } != null
      else -> true
    }
    if (!ok) badLines += index + 1
  }
  return ParsedTheme(themeOf(colors, palette), badLines)
}

private fun themeOf(colors: Map<String, Int>, palette: Map<Int, Int>): Theme {
  val base = Theme.DEFAULT
  val background = colors["background"] ?: base.background
  val foreground = colors["foreground"] ?: base.foreground
  val ansi = List(16) { palette[it] ?: base.ansi[it] }
  return Theme(
    foreground = foreground,
    background = background,
    chrome = colors["nikol-chrome"] ?: mix(background, foreground, CHROME_TOWARD_TEXT),
    cursor = colors["cursor-color"] ?: foreground,
    cursorText = colors["cursor-text"] ?: background,
    composing = foreground,
    ansi = ansi,
    agentMarks = AgentMarkColors(
      blocked = colors["nikol-agent-blocked"] ?: ansi[1],
      error = colors["nikol-agent-error"] ?: ansi[5],
      unread = colors["nikol-agent-unread"] ?: ansi[4],
      working = colors["nikol-agent-working"] ?: ansi[3],
      idle = colors["nikol-agent-idle"] ?: mix(foreground, background, 0.5f),
    ),
    extended = palette.filterKeys { it >= 16 },
    outline = colors["nikol-outline"],
    accent = colors["nikol-accent"],
    accentDim = colors["nikol-accent-dim"],
  )
}

private val COLOR_KEYS = setOf(
  "background",
  "foreground",
  "cursor-color",
  "cursor-text",
  "nikol-chrome",
  "nikol-outline",
  "nikol-accent",
  "nikol-accent-dim",
  "nikol-agent-blocked",
  "nikol-agent-error",
  "nikol-agent-unread",
  "nikol-agent-working",
  "nikol-agent-idle",
)

private fun parsePaletteEntry(value: String): Pair<Int, Int>? {
  val equals = value.indexOf('=')
  if (equals < 0) return null
  val index = value.substring(0, equals).trim().toIntOrNull()?.takeIf { it in 0..255 } ?: return null
  return parseColor(value.substring(equals + 1).trim())?.let { index to it }
}

// X11 color names, which Ghostty also takes, are refused: a table of them would cost more than the few themes that use them.
private fun parseColor(value: String): Int? {
  val hex = value.removePrefix("#")
  if (hex.length != 6 || !hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
  return hex.toInt(16)
}
