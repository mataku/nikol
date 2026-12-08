package io.github.mataku.nikol.app.chrome

private const val ELLIPSIS = "…"

/**
 * [text] shortened in its middle until [fits] takes it: whole folders between the first and the last go first, so that the repository and the worktree stay readable,
 * then the start of the last folder, then characters from the middle. When nothing else fits, the ellipsis alone.
 */
fun middleShortened(text: String, fits: (String) -> Boolean): String {
  if (fits(text)) return text
  if (!fits(ELLIPSIS)) return ELLIPSIS
  val parts = text.split('/')
  if (parts.size > 2) {
    longestFitting(parts.size - 2, fits) { kept -> "${parts.first()}/$ELLIPSIS/${parts.takeLast(kept).joinToString("/")}" }?.let { return it }
  }
  if (parts.size > 1) {
    val last = parts.last()
    longestFitting(last.length - 1, fits) { kept -> "${parts.first()}/$ELLIPSIS" + last.takeLast(kept).trimStartSurrogate() }?.let { return it }
  }
  return longestFitting(text.length - 1, fits) { kept ->
    text.take((kept + 1) / 2).trimEndSurrogate() + ELLIPSIS + text.takeLast(kept / 2).trimStartSurrogate()
  } ?: ELLIPSIS
}

// A binary search rather than trying each length in turn: every try measures text, and a candidate keeping fewer characters is never wider.
private fun longestFitting(most: Int, fits: (String) -> Boolean, candidate: (Int) -> String): String? {
  var low = 1
  var high = most
  var found: String? = null
  while (low <= high) {
    val kept = (low + high) / 2
    val shown = candidate(kept)
    if (fits(shown)) {
      found = shown
      low = kept + 1
    } else {
      high = kept - 1
    }
  }
  return found
}

private fun String.trimEndSurrogate(): String = if (isNotEmpty() && last().isHighSurrogate()) dropLast(1) else this

private fun String.trimStartSurrogate(): String = if (isNotEmpty() && first().isLowSurrogate()) drop(1) else this
