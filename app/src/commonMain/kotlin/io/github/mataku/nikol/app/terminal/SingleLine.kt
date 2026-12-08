package io.github.mataku.nikol.app.terminal

import io.github.mataku.nikol.lens.core.visibleText

/** [text] as one visible line of at most [limit] characters, or null when nothing visible is left. */
fun singleLine(text: String, limit: Int): String? {
  val line = visibleText(text).map { if (it.isISOControl()) ' ' else it }.joinToString("").trim()
  if (line.isEmpty()) return null
  if (line.length <= limit) return line
  val cut = line.take(limit)
  return (if (cut.last().isHighSurrogate()) cut.dropLast(1) else cut).trimEnd()
}
