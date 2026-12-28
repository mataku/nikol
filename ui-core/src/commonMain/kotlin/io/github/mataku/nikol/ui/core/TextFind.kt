package io.github.mataku.nikol.ui.core

/** The most matches a search in a text field keeps: each is drawn, and one letter typed as the query can match most of a long text. */
const val MAX_FIND_MATCHES = 1_000

/** Where [query] starts in [text], whatever the case of either, in order and without overlap, up to [limit] places. */
fun findMatches(text: CharSequence, query: String, limit: Int = MAX_FIND_MATCHES): List<Int> {
  if (query.isEmpty()) return emptyList()
  val starts = ArrayList<Int>()
  var from = 0
  while (starts.size < limit) {
    val at = text.indexOf(query, from, ignoreCase = true)
    if (at < 0) break
    starts += at
    from = at + query.length
  }
  return starts
}

/** The index in [starts] of the first match at or after [cursor], or of the first one when none follows. */
fun matchFrom(starts: List<Int>, cursor: Int): Int = starts.indexOfFirst { it >= cursor }.coerceAtLeast(0)

/** The match after or before [current] of [total], going round at the ends. */
fun stepMatch(current: Int, total: Int, forward: Boolean): Int = if (total == 0) 0 else (current + (if (forward) 1 else total - 1)) % total

/** What the find bar says beside the query, in the words of the terminal's bar; a + marks a count cut at [MAX_FIND_MATCHES]. */
fun textFindLabel(query: String, current: Int, total: Int): String = when {
  query.isEmpty() -> ""
  total == 0 -> "No results"
  else -> "${current + 1} / $total${if (total >= MAX_FIND_MATCHES) "+" else ""}"
}
