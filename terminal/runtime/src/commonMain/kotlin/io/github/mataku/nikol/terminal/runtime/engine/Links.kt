package io.github.mataku.nikol.terminal.runtime.engine

/** One cell of a line: its text, empty for the second half of a wide character, and the OSC 8 link it carries, if any. */
data class LinkCell(val text: String, val uri: String? = null)

/** A link to open; [confirm] asks first, for a link whose shown text is not the address it opens. */
data class LinkTarget(val url: String, val confirm: Boolean)

object Links {
  const val MAX_URL_LENGTH = 2048

  private const val SCHEME = "https://"
  private const val ASCII_MAX = 0x7F
  private val URL = Regex("""https://[A-Za-z0-9\-._~:/?#\[\]@!$&'()*+,;=%]+""")
  private const val TRAILING = ".,;:!?'\""
  private val CLOSING = mapOf(')' to '(', ']' to '[')

  /** The link at [index] of [cells], a line that may span soft-wrapped rows. */
  fun at(cells: List<LinkCell>, index: Int): LinkTarget? {
    val cell = cells.getOrNull(index) ?: return null
    val uri = cell.uri
    return if (uri != null) osc8(cells, index, uri) else shown(cells, index)
  }

  private fun osc8(cells: List<LinkCell>, index: Int, uri: String): LinkTarget? {
    if (!isOpenable(uri)) return null
    var start = index
    while (start > 0 && cells[start - 1].uri == uri) start--
    var end = index
    while (end < cells.lastIndex && cells[end + 1].uri == uri) end++
    val text = (start..end).joinToString("") { cells[it].text }.trim()
    return LinkTarget(uri, confirm = text != uri || uri.any { it.code > ASCII_MAX } || hasUserInfo(uri))
  }

  private fun shown(cells: List<LinkCell>, index: Int): LinkTarget? {
    val text = StringBuilder()
    var clicked = -1
    cells.forEachIndexed { i, cell ->
      if (i == index) clicked = text.length
      text.append(cell.text)
    }
    if (cells[index].text.isEmpty()) return null
    val match = URL.findAll(text).firstOrNull { clicked in it.range } ?: return null
    if (match.value.length > MAX_URL_LENGTH) return null
    val url = trimEnd(match.value)
    if (clicked >= match.range.first + url.length || !isOpenable(url)) return null
    return LinkTarget(url, confirm = hasUserInfo(url))
  }

  private fun trimEnd(url: String): String {
    val counts = HashMap<Char, Int>()
    for (c in url) if (c in CLOSING.keys || c in CLOSING.values) counts[c] = (counts[c] ?: 0) + 1
    var end = url.length
    while (end > 0) {
      val last = url[end - 1]
      val open = CLOSING[last]
      val unbalanced = open != null && (counts[open] ?: 0) < (counts[last] ?: 0)
      if (last !in TRAILING && !unbalanced) break
      counts[last]?.let { counts[last] = it - 1 }
      end--
    }
    return url.substring(0, end)
  }

  // A user name before the host reads as the host at a glance: https://bank.example@evil.example opens evil.example.
  private fun hasUserInfo(url: String): Boolean = '@' in url.substring(SCHEME.length).substringBefore('/').substringBefore('?').substringBefore('#')

  // Programs choose an OSC 8 link's address, so one with spaces, controls or invisible characters such as direction overrides could open a page other than the one the confirmation shows.
  private fun isOpenable(url: String): Boolean =
    url.startsWith(SCHEME) &&
      url.length in SCHEME.length + 1..MAX_URL_LENGTH &&
      url.none { it.isWhitespace() || it.isISOControl() || it.category == CharCategory.FORMAT || it.isSurrogate() }
}
